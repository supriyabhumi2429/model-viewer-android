package com.supriya.modelviewer

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.SurfaceView
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.Toast
import com.google.android.filament.gltfio.Gltfio
import com.supriya.modelviewer.render.FilamentRenderer
import com.supriya.modelviewer.render.ModelSlot
import com.supriya.modelviewer.ui.ModelContainerView

class MainActivity : Activity() {

    companion object {
        init {
            Gltfio.init()
        }
    }

    private lateinit var filament: FilamentRenderer
    private lateinit var root: FrameLayout
    private lateinit var addButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = FrameLayout(this)
        val surfaceView = SurfaceView(this)
        root.addView(surfaceView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        addButton = Button(this).apply {
            text = "+ Add model"
            setOnClickListener { showModelPicker() }
        }
        root.addView(
            addButton,
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                setMargins(dp(16), dp(16), dp(16), dp(48))
            },
        )
        setContentView(root)

        filament = FilamentRenderer(this, surfaceView)
    }

    private fun showModelPicker() {
        val files = assets.list("models")?.filter { it.endsWith(".glb") }?.sorted().orEmpty()
        val names = files.map { it.removeSuffix(".glb").replaceFirstChar { c -> c.uppercase() } }

        AlertDialog.Builder(this)
            .setTitle("Add model")
            .setItems(names.toTypedArray()) { _, which -> addModel(files[which], names[which]) }
            .show()
    }

    private fun addModel(file: String, title: String) {
        // Disable the button while loading: avoids double taps and keeps one load at a time.
        addButton.isEnabled = false
        addButton.text = "Loading…"

        filament.addModelAsync("models/$file") { slot ->
            addButton.isEnabled = true
            addButton.text = "+ Add model"

            if (slot == null) {
                Toast.makeText(this, "Could not load $title", Toast.LENGTH_SHORT).show()
                return@addModelAsync
            }
            showContainer(slot, title)
        }
    }

    private fun showContainer(slot: ModelSlot, title: String) {
        val container = ModelContainerView(this, slot, title)
        val size = (resources.displayMetrics.widthPixels * 0.6f).toInt()
        val offset = dp(40) * (filament.slots.size - 1)
        val params = FrameLayout.LayoutParams(size, size).apply {
            leftMargin = dp(16) + offset / 2
            topMargin = dp(80) + offset
        }

        container.onActivated = {
            container.bringToFront()    // Android view on top
            addButton.bringToFront()    // keep the Add button above every box
            filament.bringToFront(slot) // 3D drawn on top
        }

        container.onCloseRequested = {
            root.removeView(container)  // remove the box from the screen
            filament.removeModel(slot)  // free the model's GPU and CPU memory
        }

        // Insert below the Add button so the button stays on top.
        root.addView(container, root.childCount - 1, params)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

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