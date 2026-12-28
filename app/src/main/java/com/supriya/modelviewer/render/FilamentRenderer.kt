package com.supriya.modelviewer.render

import android.content.Context
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.SwapChain
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Owns the single Filament engine, surface and render loop for all models. */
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

    /** Draw order = z-order: later slots are drawn on top. */
    val slots = mutableListOf<ModelSlot>()
    private var surfaceHeight = 0

    init {
        renderer.setClearOptions(Renderer.ClearOptions(0.11, 0.12, 0.14, 1.0, 0, true, true))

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
            }
        })
        uiHelper.attachTo(surfaceView)
    }

    fun addModel(assetPath: String): ModelSlot {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buffer.put(bytes)
        buffer.rewind()

        val asset = assetLoader.createAsset(buffer)
            ?: error("Could not parse $assetPath")
        resourceLoader.loadResources(asset)
        asset.releaseSourceData()

        val slot = ModelSlot(engine, assetLoader, asset, indirectLight, sun)
        slots += slot
        return slot
    }

    fun removeModel(slot: ModelSlot) {
        if (slots.remove(slot)) slot.destroy()
    }

    /** Draws this slot last, i.e. on top of the others. */
    fun bringToFront(slot: ModelSlot) {
        if (slots.remove(slot)) slots.add(slot)
    }

    fun start() = choreographer.postFrameCallback(this)

    fun stop() = choreographer.removeFrameCallback(this)

    override fun doFrame(frameTimeNanos: Long) {
        choreographer.postFrameCallback(this)
        val sc = swapChain ?: return
        if (renderer.beginFrame(sc, frameTimeNanos)) {
            for (slot in slots) {
                slot.updateViewport(surfaceHeight)
                renderer.render(slot.view)
            }
            renderer.endFrame()
        }
    }

    fun destroy() {
        stop()
        slots.forEach { it.destroy() }
        slots.clear()
        uiHelper.detach()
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