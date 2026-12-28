package com.supriya.modelviewer.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.supriya.modelviewer.render.ModelSlot

/** The two gesture modes. They must never mix. */
enum class InteractionMode { NORMAL, INTERACT }

/** Transparent box drawn over the 3D surface. Its screen rect drives the model's viewport. */
class ModelContainerView(
    context: Context,
    val slot: ModelSlot,
    title: String,
) : FrameLayout(context) {

    var mode = InteractionMode.NORMAL

    /** Called when the user touches this box, so the host can bring it to the front. */
    var onActivated: (() -> Unit)? = null

    private val minSize = dp(120)
    private var lastX = 0f
    private var lastY = 0f

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (mode == InteractionMode.NORMAL) resizeBy(detector.scaleFactor)
                return true
            }
        },
    )

    init {
        background = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            setStroke(dp(2), Color.parseColor("#99FFFFFF"))
        }

        val label = TextView(context).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                onActivated?.invoke()
                rememberPointer(event, 0)
            }

            MotionEvent.ACTION_POINTER_UP -> {
                // One finger lifted during a pinch: continue from the finger that stays, no jump.
                val remaining = if (event.actionIndex == 0) 1 else 0
                rememberPointer(event, remaining)
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount == 1 && !scaleDetector.isInProgress) {
                    when (mode) {
                        InteractionMode.NORMAL -> moveWithFinger(event)
                        InteractionMode.INTERACT -> Unit // Step 16: rotate the model
                    }
                }
            }
        }
        return true
    }

    /** Stores the finger position in parent coordinates (stable while this view moves). */
    private fun rememberPointer(event: MotionEvent, index: Int) {
        lastX = x + event.getX(index)
        lastY = y + event.getY(index)
    }

    private fun moveWithFinger(event: MotionEvent) {
        val fingerX = x + event.getX(0)
        val fingerY = y + event.getY(0)
        translationX += fingerX - lastX
        translationY += fingerY - lastY
        lastX = fingerX
        lastY = fingerY
        keepOnScreen()
        syncBounds()
    }

    private fun resizeBy(factor: Float) {
        val parentView = parent as? View ?: return
        val maxSize = maxOf(parentView.width, parentView.height)
        val params = layoutParams
        val newWidth = (params.width * factor).toInt().coerceIn(minSize, maxSize)
        val newHeight = (params.height * factor).toInt().coerceIn(minSize, maxSize)

        // Grow or shrink around the centre, not the top-left corner.
        translationX -= (newWidth - params.width) / 2f
        translationY -= (newHeight - params.height) / 2f

        params.width = newWidth
        params.height = newHeight
        layoutParams = params // triggers layout -> onLayout -> syncBounds
    }

    /** Keeps at least 48dp of the box visible so it can always be grabbed again. */
    private fun keepOnScreen() {
        val parentView = parent as? View ?: return
        val keep = dp(48)
        val w = layoutParams.width
        val h = layoutParams.height
        translationX = (left + translationX)
            .coerceIn((keep - w).toFloat(), (parentView.width - keep).toFloat()) - left
        translationY = (top + translationY)
            .coerceIn((keep - h).toFloat(), (parentView.height - keep).toFloat()) - top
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