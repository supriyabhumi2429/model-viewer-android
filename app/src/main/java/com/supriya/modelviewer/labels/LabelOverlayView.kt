package com.supriya.modelviewer.labels

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View
import com.supriya.modelviewer.render.ModelSlot
import kotlin.math.sqrt

/** Draws part labels (dot + connector line + text) on top of one model's box. */
class LabelOverlayView(context: Context, private val slot: ModelSlot) : View(context) {

    // Reused every draw: no allocations in onDraw (avoids GC pauses on low-end phones).
    private val positions = FloatArray(slot.labels.size * 3)
    private val rect = RectF()
    private val density = resources.displayMetrics.density
    private val padding = 4 * density
    private val labelOffset = 28 * density
    private val dotRadius = 3 * density
    private val corner = 4 * density

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, resources.displayMetrics)
    }
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 20, 22, 28)
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD54F")
        strokeWidth = 1.5f * density
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD54F")
    }

    override fun onDraw(canvas: Canvas) {
        if (slot.labels.isEmpty() || width == 0 || height == 0) return
        slot.projectLabels(width, height, positions)

        val centerX = width / 2f
        val centerY = height / 2f
        val textHeight = textPaint.descent() - textPaint.ascent()
        val textBaselineShift = -(textPaint.ascent() + textPaint.descent()) / 2f

        for (i in slot.labels.indices) {
            val base = i * 3
            if (positions[base + 2] == 0f) continue // behind the camera

            val anchorX = positions[base]
            val anchorY = positions[base + 1]

            // Push the label outward from the box centre so labels spread around the model.
            var dirX = anchorX - centerX
            var dirY = anchorY - centerY
            val length = sqrt(dirX * dirX + dirY * dirY)
            if (length < 1f) {
                dirX = 0f
                dirY = -1f
            } else {
                dirX /= length
                dirY /= length
            }

            val text = slot.labels[i].text
            val halfW = textPaint.measureText(text) / 2f + padding
            val halfH = textHeight / 2f + padding
            val labelX = (anchorX + dirX * labelOffset).coerceIn(halfW, maxOf(halfW, width - halfW))
            val labelY = (anchorY + dirY * labelOffset).coerceIn(halfH, maxOf(halfH, height - halfH))

            canvas.drawLine(anchorX, anchorY, labelX, labelY, linePaint)
            canvas.drawCircle(anchorX, anchorY, dotRadius, dotPaint)
            rect.set(labelX - halfW, labelY - halfH, labelX + halfW, labelY + halfH)
            canvas.drawRoundRect(rect, corner, corner, backgroundPaint)
            canvas.drawText(text, labelX - halfW + padding, labelY + textBaselineShift, textPaint)
        }
    }
}
