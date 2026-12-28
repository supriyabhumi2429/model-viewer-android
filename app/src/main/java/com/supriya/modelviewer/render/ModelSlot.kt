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
import kotlin.math.sqrt

/** One 3D model on screen: its own scene, camera and view (viewport). */
class ModelSlot(
    private val engine: Engine,
    private val assetLoader: AssetLoader,
    val asset: FilamentAsset,
    indirectLight: IndirectLight,
    sunEntity: Int,
) {
    val scene: Scene = engine.createScene()
    private val cameraEntity: Int = EntityManager.get().create()
    val camera: Camera = engine.createCamera(cameraEntity)
    val view: View = engine.createView()

    /** Container rectangle in screen pixels (top-left origin). Written by the UI. */
    val screenRect = Rect()
    private val appliedRect = Rect()
    private var appliedSurfaceHeight = -1

    private val center = FloatArray(3)
    private var radius = 1f

    init {
        scene.setIndirectLight(indirectLight)
        scene.addEntity(sunEntity)
        scene.addEntities(asset.entities)

        view.setScene(scene)
        view.setCamera(camera)
        view.setShadowingEnabled(false)
        view.setAntiAliasing(View.AntiAliasing.NONE)
        view.setDithering(View.Dithering.NONE)

        camera.setExposure(16f, 1f / 125f, 100f)

        val box = asset.boundingBox
        box.getCenter(center)
        val h = box.halfExtent
        radius = sqrt(h[0] * h[0] + h[1] * h[1] + h[2] * h[2]).coerceAtLeast(0.001f)

        camera.lookAt(
            center[0].toDouble(), center[1].toDouble(), (center[2] + radius * 2.5f).toDouble(),
            center[0].toDouble(), center[1].toDouble(), center[2].toDouble(),
            0.0, 1.0, 0.0,
        )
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

        val aspect = screenRect.width().toDouble() / screenRect.height()
        camera.setProjection(45.0, aspect, radius * 0.05, radius * 10.0, Camera.Fov.VERTICAL)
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