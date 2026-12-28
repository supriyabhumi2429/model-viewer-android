package com.supriya.modelviewer

import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)

        val message = TextView(this).apply {
            text = "Model Viewer: Views setup OK"
            textSize = 20f
            gravity = Gravity.CENTER
        }

        root.addView(message)
        setContentView(root)
    }
}