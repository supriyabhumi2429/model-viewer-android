package com.supriya.modelviewer.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import com.supriya.modelviewer.render.ModelSlot

/** Transparent box drawn over the 3D surface. Its screen rect drives the model's viewport. */
class ModelContainerView(
    context: Context,
    val slot: ModelSlot,
    title: String,
) : FrameLayout(context) {

    init {
        background = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            setStroke(dp(2), Color.parseColor("#99FFFFFF"))
            cornerRadius = dp(8).toFloat()
        }

        val label = TextView(context).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        syncBounds()
    }

    /** Copies this view's on-screen rectangle into the slot, so the renderer can update the viewport. */
    fun syncBounds() {
        slot.screenRect.set(x.toInt(), y.toInt(), (x + width).toInt(), (y + height).toInt())
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}