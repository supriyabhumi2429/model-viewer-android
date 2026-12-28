package com.supriya.modelviewer.render

import android.graphics.Rect
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.supriya.modelviewer.labels.LabelDef
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A label resolved to a fixed world-space anchor point. */
class LabelAnchor(val text: String, val x: Float, val y: Float, val z: Float)

/** One 3D model on screen: its own scene, camera and view (viewport). */
class ModelSlot(
    private val engine: Engine,
    private val assetLoader: AssetLoader,
    val asset: FilamentAsset,
    indirectLight: IndirectLight,
    sunEntity: Int,
    labelDefs: List<LabelDef>,
) {
    val scene: Scene = engine.createScene()
    private val cameraEntity: Int = EntityManager.get().create()
    val camera: Camera = engine.createCamera(cameraEntity)
    val view: View = engine.createView()

    /** Called whenever something visible changes, so the renderer can draw a new frame. */
    var onChanged: (() -> Unit)? = null

    /** Container rectangle in screen pixels (top-left origin). Written by the UI via setScreenRect. */
    val screenRect = Rect()
    private val appliedRect = Rect()
    private var appliedSurfaceHeight = -1
    private var projWidth = -1
    private var projHeight = -1

    private val center = FloatArray(3)
    private var radius = 1f

    // Orbit camera state (interaction mode).
    private var yaw = 0.0
    private var pitch = 0.0
    private var distance = 1.0

    /** Part labels; world positions never change because we move the camera, not the model. */
    val labels: List<LabelAnchor>
    private val viewMatrix = DoubleArray(16)
    private val projMatrix = DoubleArray(16)

    init {
        scene.setIndirectLight(indirectLight)
        scene.addEntity(sunEntity)
        scene.addEntities(asset.entities)

        view.setScene(scene)
        view.setCamera(camera)
        view.setShadowingEnabled(false)
        view.setAntiAliasing(View.AntiAliasing.NONE)
        view.setDithering(View.Dithering.NONE)

        // Low-end GPU settings: render the 3D at 75% resolution (upscaled) and use a
        // smaller HDR colour buffer. Labels and UI stay sharp because they are Android views.
        view.setDynamicResolutionOptions(View.DynamicResolutionOptions().apply {
            enabled = true
            minScale = RENDER_SCALE
            maxScale = RENDER_SCALE
        })
        view.setRenderQuality(View.RenderQuality().apply {
            hdrColorBuffer = View.QualityLevel.LOW
        })

        camera.setExposure(16f, 1f / 125f, 100f)

        val box = asset.boundingBox
        box.getCenter(center)
        val h = box.halfExtent
        radius = sqrt(h[0] * h[0] + h[1] * h[1] + h[2] * h[2]).coerceAtLeast(0.001f)
        distance = radius * 2.5
        applyCamera()

        labels = resolveLabels(labelDefs)
    }

    /** Updates the box rectangle; requests a frame only if it actually changed. */
    fun setScreenRect(left: Int, top: Int, right: Int, bottom: Int) {
        if (screenRect.left == left && screenRect.top == top &&
            screenRect.right == right && screenRect.bottom == bottom
        ) return
        screenRect.set(left, top, right, bottom)
        onChanged?.invoke()
    }

    /** Finds each labelled node in the loaded scene and reads its world position once. */
    private fun resolveLabels(defs: List<LabelDef>): List<LabelAnchor> {
        val transformManager = engine.transformManager
        val world = FloatArray(16)
        return defs.mapNotNull { def ->
            val entity = asset.getFirstEntityByName(def.nodeName)
            if (entity == 0 || !transformManager.hasComponent(entity)) return@mapNotNull null
            transformManager.getWorldTransform(transformManager.getInstance(entity), world)
            // Column-major 4x4: translation is in elements 12, 13, 14.
            LabelAnchor(def.text, world[12], world[13], world[14])
        }
    }

    /** One-finger drag in interaction mode: rotate around the model. */
    fun orbit(dxPx: Float, dyPx: Float, viewWidthPx: Int) {
        val radiansPerPixel = Math.PI / viewWidthPx.coerceAtLeast(1)
        yaw -= dxPx * radiansPerPixel
        pitch = (pitch + dyPx * radiansPerPixel).coerceIn(-1.4, 1.4)
        applyCamera()
    }

    /** Two-finger pinch in interaction mode: move the camera closer or further. */
    fun zoom(scaleFactor: Float) {
        distance = (distance / scaleFactor).coerceIn(radius * 0.8, radius * 8.0)
        applyCamera()
    }

    private fun applyCamera() {
        val cx = center[0].toDouble()
        val cy = center[1].toDouble()
        val cz = center[2].toDouble()
        val eyeX = cx + distance * cos(pitch) * sin(yaw)
        val eyeY = cy + distance * sin(pitch)
        val eyeZ = cz + distance * cos(pitch) * cos(yaw)
        camera.lookAt(eyeX, eyeY, eyeZ, cx, cy, cz, 0.0, 1.0, 0.0)
        onChanged?.invoke()
    }

    private fun ensureProjection(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        if (width == projWidth && height == projHeight) return
        projWidth = width
        projHeight = height
        camera.setProjection(45.0, width.toDouble() / height, radius * 0.05, radius * 10.0, Camera.Fov.VERTICAL)
    }

    /** Applies screenRect to the Filament viewport, only when something changed. */
    fun updateViewport(surfaceHeight: Int) {
        if (screenRect.width() <= 0 || screenRect.height() <= 0) return
        if (screenRect == appliedRect && surfaceHeight == appliedSurfaceHeight) return
        appliedRect.set(screenRect)
        appliedSurfaceHeight = surfaceHeight

        // Android: origin top-left. Filament: origin bottom-left.
        val bottom = surfaceHeight - screenRect.bottom
        view.setViewport(Viewport(screenRect.left, bottom, screenRect.width(), screenRect.height()))
        ensureProjection(screenRect.width(), screenRect.height())
    }

    /**
     * Projects every label anchor into box-local pixels.
     * out[i*3] = x, out[i*3+1] = y, out[i*3+2] = 1 if in front of the camera, else 0.
     */
    fun projectLabels(width: Int, height: Int, out: FloatArray) {
        if (width <= 0 || height <= 0) return
        ensureProjection(width, height)
        camera.getViewMatrix(viewMatrix)
        camera.getProjectionMatrix(projMatrix)
        val v = viewMatrix
        val p = projMatrix

        for (i in labels.indices) {
            val a = labels[i]
            val wx = a.x.toDouble()
            val wy = a.y.toDouble()
            val wz = a.z.toDouble()

            // World -> view space (column-major matrix).
            val vx = v[0] * wx + v[4] * wy + v[8] * wz + v[12]
            val vy = v[1] * wx + v[5] * wy + v[9] * wz + v[13]
            val vz = v[2] * wx + v[6] * wy + v[10] * wz + v[14]

            // View -> clip space.
            val cx = p[0] * vx + p[4] * vy + p[8] * vz + p[12]
            val cy = p[1] * vx + p[5] * vy + p[9] * vz + p[13]
            val cw = p[3] * vx + p[7] * vy + p[11] * vz + p[15]

            val o = i * 3
            if (cw <= 1e-6) {
                out[o + 2] = 0f
                continue
            }
            // Clip -> NDC (-1..1) -> pixels. Y is flipped because screen Y grows downward.
            out[o] = ((cx / cw * 0.5 + 0.5) * width).toFloat()
            out[o + 1] = ((0.5 - cy / cw * 0.5) * height).toFloat()
            out[o + 2] = 1f
        }
    }

    fun destroy() {
        scene.removeEntities(asset.entities)
        assetLoader.destroyAsset(asset)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        EntityManager.get().destroy(cameraEntity)
    }
}

private const val RENDER_SCALE = 0.75f