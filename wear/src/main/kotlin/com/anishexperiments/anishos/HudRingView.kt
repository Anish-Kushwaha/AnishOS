package com.anishexperiments.anishos

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/**
 * Hardware-accelerated circular AMOLED orbital HUD ring for Galaxy Watch / Pixel Watch.
 * Renders battery arc, RAM arc, focus arc, subtle bezel tick marks, and rotary highlight.
 */
class HudRingView(context: Context) : View(context) {
    var accentColor: Int = Color.parseColor("#00B7FF")
        set(value) { field = value; invalidate() }
    var batteryPct: Int = 80
        set(value) { field = value.coerceIn(0, 100); invalidate() }
    var ramPct: Int = 35
        set(value) { field = value.coerceIn(0, 100); invalidate() }
    var focusPct: Int = 0
        set(value) { field = value.coerceIn(0, 100); invalidate() }
    var aodDim: Boolean = false
        set(value) { field = value; invalidate() }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(60, 200, 230, 255)
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val density = resources.displayMetrics.density
        val outerStroke = 3.5f * density
        val rOuter = (size / 2f) - outerStroke - (2f * density)

        // Outer track
        trackPaint.strokeWidth = outerStroke
        trackPaint.color = Color.argb(38, 255, 255, 255)
        rect.set(cx - rOuter, cy - rOuter, cx + rOuter, cy + rOuter)
        canvas.drawOval(rect, trackPaint)

        // Battery orbital arc
        arcPaint.strokeWidth = outerStroke
        arcPaint.color = if (aodDim) Color.argb(85, 255, 255, 255) else accentColor
        canvas.drawArc(rect, -90f, (batteryPct / 100f) * 360f, false, arcPaint)

        // Subtle inner tick ring (24 marks)
        if (!aodDim) {
            tickPaint.strokeWidth = 1f * density
            val rTickIn = rOuter - 7f * density
            val rTickOut = rOuter - 4f * density
            for (i in 0 until 24) {
                val angle = Math.toRadians((i * 15.0) - 90.0)
                val cos = kotlin.math.cos(angle).toFloat()
                val sin = kotlin.math.sin(angle).toFloat()
                tickPaint.color = if (i % 6 == 0) Color.argb(140, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                else Color.argb(45, 200, 230, 255)
                canvas.drawLine(cx + cos * rTickIn, cy + sin * rTickIn, cx + cos * rTickOut, cy + sin * rTickOut, tickPaint)
            }

            // Optional inner Focus progress arc
            if (focusPct > 0) {
                val rInner = rOuter - 11f * density
                rect.set(cx - rInner, cy - rInner, cx + rInner, cy + rInner)
                arcPaint.strokeWidth = 2f * density
                arcPaint.color = Color.argb(180, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                canvas.drawArc(rect, -90f, (focusPct / 100f) * 360f, false, arcPaint)
            }
        }
    }
}
