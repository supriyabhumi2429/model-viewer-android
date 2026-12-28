package com.supriya.modelviewer

import android.app.Activity
import android.os.Bundle
import android.view.SurfaceView
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import com.google.android.filament.gltfio.Gltfio
import com.supriya.modelviewer.render.FilamentRenderer

class MainActivity : Activity() {

    companion object {
        init {
            Gltfio.init()
        }
    }

    private lateinit var filament: FilamentRenderer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        val surfaceView = SurfaceView(this)
        root.addView(surfaceView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)

        filament = FilamentRenderer(this, surfaceView)
        filament.addModel("models/bulb.glb")
    }

    override fun onResume() {
        super.onResume()
        filament.start()
    }

    override fun onPause() {
        super.onPause()
        filament.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        filament.destroy()
    }
}