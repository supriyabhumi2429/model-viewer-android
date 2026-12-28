package com.supriya.modelviewer.render

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.supriya.modelviewer.labels.GlbLabelParser
import com.supriya.modelviewer.labels.LabelDef
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Owns the single Filament engine, surface and render loop for all models.
 *
 * Performance notes:
 * - One engine, one swap chain, one View per model (viewports), never one surface per model.
 * - Render on demand: a frame is drawn only when something changed (gesture, load, close).
 *   When nothing moves, the GPU is idle: no battery drain, no heat, no thermal throttling.
 * - File reading and label parsing run on a background thread; textures decode on
 *   Filament's worker threads (async ResourceLoader), so the UI never freezes while loading.
 */
class FilamentRenderer(
    private val context: Context,
    surfaceView: SurfaceView,
) : Choreographer.FrameCallback {

    val engine: Engine = Engine.create()
    private val renderer: Renderer = engine.createRenderer()
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private var swapChain: SwapChain? = null
    private val choreographer = Choreographer.getInstance()

    private val materialProvider = UbershaderProvider(engine)
    private val assetLoader = AssetLoader(engine, materialProvider, EntityManager.get())
    private val resourceLoader = ResourceLoader(engine)

    private val sun: Int = EntityManager.get().create()
    private val indirectLight: IndirectLight

    // Empty full-screen view drawn first every frame, so the screen is cleared
    // even when no models are loaded (otherwise the last frame stays on screen).
    private val backgroundScene: Scene = engine.createScene()
    private val backgroundCameraEntity: Int = EntityManager.get().create()
    private val backgroundCamera: Camera = engine.createCamera(backgroundCameraEntity)
    private val backgroundView: View = engine.createView()

    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Draw order = z-order: later slots are drawn on top. */
    val slots = mutableListOf<ModelSlot>()
    private var surfaceHeight = 0

    private var running = false
    private var frameRequested = false
    private var destroyed = false

    /** Asset whose textures are still uploading asynchronously (one at a time). */
    private var asyncAsset: FilamentAsset? = null

    init {
        renderer.setClearOptions(Renderer.ClearOptions(0.11, 0.12, 0.14, 1.0, 0, true, true))

        backgroundView.setScene(backgroundScene)
        backgroundView.setCamera(backgroundCamera)
        backgroundView.setPostProcessingEnabled(false)

        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1f, 1f, 1f)
            .intensity(100_000f)
            .direction(0.3f, -1f, -0.5f)
            .castShadows(false)
            .build(engine, sun)

        indirectLight = IndirectLight.Builder()
            .irradiance(1, floatArrayOf(1f, 1f, 1f))
            .intensity(30_000f)
            .build(engine)

        uiHelper.setRenderCallback(object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = engine.createSwapChain(surface)
                requestRender()
            }

            override fun onDetachedFromSurface() {
                swapChain?.let {
                    engine.destroySwapChain(it)
                    engine.flushAndWait()
                }
                swapChain = null
            }

            override fun onResized(width: Int, height: Int) {
                surfaceHeight = height
                backgroundView.setViewport(Viewport(0, 0, width, height))
                requestRender()
            }
        })
        uiHelper.attachTo(surfaceView)
    }

    /**
     * Loads a model without blocking the UI thread.
     * Reading the file and parsing labels happen on a background thread; Filament calls
     * (which must stay on the main thread) happen when the data is ready.
     * [onLoaded] receives null if the file could not be loaded.
     */
    fun addModelAsync(assetPath: String, onLoaded: (ModelSlot?) -> Unit) {
        ioExecutor.execute {
            val prepared: Pair<ByteBuffer, List<LabelDef>>? = try {
                val bytes = context.assets.open(assetPath).use { it.readBytes() }
                val labelDefs = GlbLabelParser.parse(bytes)
                val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
                buffer.put(bytes)
                buffer.rewind()
                buffer to labelDefs
            } catch (e: Exception) {
                null
            }
            mainHandler.post {
                if (destroyed) return@post
                onLoaded(prepared?.let { (buffer, labels) -> createSlot(buffer, labels) })
            }
        }
    }

    private fun createSlot(buffer: ByteBuffer, labelDefs: List<LabelDef>): ModelSlot? {
        val asset = assetLoader.createAsset(buffer) ?: return null

        val slot = ModelSlot(engine, assetLoader, asset, indirectLight, sun, labelDefs)
        slot.onChanged = { requestRender() }

        if (asyncAsset == null && resourceLoader.asyncBeginLoad(asset)) {
            // Textures decode on Filament's worker threads; doFrame() finishes the upload.
            asyncAsset = asset
        } else {
            // Fallback: another load is still running, so load this one synchronously.
            resourceLoader.loadResources(asset)
            asset.releaseSourceData()
            resourceLoader.evictResourceData()
        }

        slots += slot
        requestRender()
        return slot
    }

    fun removeModel(slot: ModelSlot) {
        if (!slots.remove(slot)) return
        if (slot.asset == asyncAsset) {
            resourceLoader.asyncCancelLoad()
            asyncAsset = null
        }
        slot.onChanged = null
        slot.destroy()
        requestRender()
    }

    /** Draws this slot last, i.e. on top of the others. */
    fun bringToFront(slot: ModelSlot) {
        if (slots.remove(slot)) slots.add(slot)
        requestRender()
    }

    /** Schedules exactly one frame on the next vsync (no-op if one is already scheduled). */
    fun requestRender() {
        if (!running || frameRequested) return
        frameRequested = true
        choreographer.postFrameCallback(this)
    }

    fun start() {
        running = true
        requestRender()
    }

    fun stop() {
        running = false
        frameRequested = false
        choreographer.removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        frameRequested = false
        val sc = swapChain ?: return // a new surface will request a frame

        updateAsyncLoad()

        if (renderer.beginFrame(sc, frameTimeNanos)) {
            renderer.render(backgroundView)
            for (slot in slots) {
                slot.updateViewport(surfaceHeight)
                renderer.render(slot.view)
            }
            renderer.endFrame()
        } else {
            // Filament skipped this frame (GPU still busy). Try again on the next vsync.
            requestRender()
        }
    }

    /** Finishes asynchronous texture uploads a little each frame. */
    private fun updateAsyncLoad() {
        val asset = asyncAsset ?: return
        resourceLoader.asyncUpdateLoad()
        if (resourceLoader.asyncGetLoadProgress() >= 1f) {
            asset.releaseSourceData()          // CPU copy of the glb is no longer needed
            resourceLoader.evictResourceData() // free the loader's cached buffers
            asyncAsset = null
        }
        requestRender() // keep drawing until the textures are complete, then one final frame
    }

    fun destroy() {
        destroyed = true
        stop()
        ioExecutor.shutdownNow()
        if (asyncAsset != null) {
            resourceLoader.asyncCancelLoad()
            asyncAsset = null
        }
        slots.forEach {
            it.onChanged = null
            it.destroy()
        }
        slots.clear()
        uiHelper.detach()

        engine.destroyView(backgroundView)
        engine.destroyScene(backgroundScene)
        engine.destroyCameraComponent(backgroundCameraEntity)
        EntityManager.get().destroy(backgroundCameraEntity)

        resourceLoader.destroy()
        assetLoader.destroy()
        materialProvider.destroyMaterials()
        materialProvider.destroy()
        engine.destroyIndirectLight(indirectLight)
        engine.destroyEntity(sun)
        EntityManager.get().destroy(sun)
        engine.destroyRenderer(renderer)
        engine.destroy()
    }
}