package com.anishexperiments.anishos

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/**
 * Minimal, razor-sharp Linux monitor bezel ring for round Wear OS displays.
 * Replaces neon-blue glow with a clean hairline track and TTY-accent battery arc.
 */
class HudRingView(context: Context) : View(context) {
    var accentColor: Int = Color.parseColor("#3FB950")
        set(value) { field = value; invalidate() }
    var batteryPct: Int = 80
        set(value) { field = value.coerceIn(0, 100); invalidate() }
    var ramPct: Int = 35
        set(value) { field = value.coerceIn(0, 100); invalidate() }
    var aodDim: Boolean = false
        set(value) { field = value; invalidate() }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val d = resources.displayMetrics.density
        val stroke = 2.5f * d
        val r = (size / 2f) - stroke - (1.5f * d)

        trackPaint.strokeWidth = stroke
        trackPaint.color = Color.argb(40, 230, 237, 243)
        rect.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawOval(rect, trackPaint)

        arcPaint.strokeWidth = stroke
        arcPaint.color = if (aodDim) Color.argb(70, 230, 237, 243) else accentColor
        canvas.drawArc(rect, -90f, (batteryPct / 100f) * 360f, false, arcPaint)
    }
}
