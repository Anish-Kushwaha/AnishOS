package com.anishexperiments.anishos

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Minimalist flat vector icon badge for the Wear OS Kali-Dark launcher. */
class WatchIconView(
    context: Context,
    private val appId: String,
    private val bgColor: Int,
    private val fgColor: Int
) : View(context) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = bgColor }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = fgColor
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = fgColor }
    private val rect = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = minOf(width, height).toFloat()
        if (s <= 0f) return
        val ox = (width - s) / 2f
        val oy = (height - s) / 2f
        rect.set(ox, oy, ox + s, oy + s)
        canvas.drawRoundRect(rect, s * 0.28f, s * 0.28f, bgPaint)
        stroke.strokeWidth = (s * 0.08f).coerceAtLeast(1.8f)
        val cx = ox + s * 0.5f
        val cy = oy + s * 0.5f
        val u = s * 0.1f

        when (appId) {
            "terminal" -> {
                path.reset()
                path.moveTo(cx - 2f * u, cy - 1.3f * u)
                path.lineTo(cx - 0.3f * u, cy)
                path.lineTo(cx - 2f * u, cy + 1.3f * u)
                canvas.drawPath(path, stroke)
                canvas.drawLine(cx + 0.4f * u, cy + 1.3f * u, cx + 2f * u, cy + 1.3f * u, stroke)
            }
            "sysmon" -> {
                canvas.drawLine(cx - 1.8f * u, cy + 1.8f * u, cx - 1.8f * u, cy - 0.3f * u, stroke)
                canvas.drawLine(cx, cy + 1.8f * u, cx, cy - 1.8f * u, stroke)
                canvas.drawLine(cx + 1.8f * u, cy + 1.8f * u, cx + 1.8f * u, cy - 0.9f * u, stroke)
            }
            "files" -> {
                rect.set(cx - 2f * u, cy - 1.2f * u, cx + 2f * u, cy + 1.7f * u)
                canvas.drawRoundRect(rect, 0.3f * u, 0.3f * u, stroke)
                canvas.drawLine(cx - 2f * u, cy - 1.2f * u, cx - 0.4f * u, cy - 1.8f * u, stroke)
            }
            "trash" -> {
                canvas.drawLine(cx - 1.8f * u, cy - 1.2f * u, cx + 1.8f * u, cy - 1.2f * u, stroke)
                rect.set(cx - 1.3f * u, cy - 1.1f * u, cx + 1.3f * u, cy + 1.9f * u)
                canvas.drawRoundRect(rect, 0.3f * u, 0.3f * u, stroke)
            }
            "gallery" -> {
                rect.set(cx - 2f * u, cy - 1.6f * u, cx + 2f * u, cy + 1.6f * u)
                canvas.drawRoundRect(rect, 0.35f * u, 0.35f * u, stroke)
                canvas.drawCircle(cx - 0.8f * u, cy - 0.5f * u, 0.4f * u, fill)
                canvas.drawLine(cx - 1.6f * u, cy + 1.2f * u, cx + 0.2f * u, cy, stroke)
                canvas.drawLine(cx + 0.2f * u, cy, cx + 1.6f * u, cy + 1.2f * u, stroke)
            }
            "browser" -> {
                canvas.drawCircle(cx, cy, 2f * u, stroke)
                canvas.drawLine(cx - 2f * u, cy, cx + 2f * u, cy, stroke)
                rect.set(cx - 0.9f * u, cy - 2f * u, cx + 0.9f * u, cy + 2f * u)
                canvas.drawOval(rect, stroke)
            }
            "netprobe" -> {
                canvas.drawCircle(cx, cy, 2f * u, stroke)
                canvas.drawCircle(cx, cy, 0.9f * u, stroke)
                canvas.drawLine(cx, cy, cx + 1.6f * u, cy - 1.2f * u, stroke)
            }
            "vulnaudit" -> {
                path.reset()
                path.moveTo(cx, cy - 2.1f * u)
                path.lineTo(cx + 1.8f * u, cy - 1.1f * u)
                path.lineTo(cx + 1.4f * u, cy + 0.8f * u)
                path.lineTo(cx, cy + 2.1f * u)
                path.lineTo(cx - 1.4f * u, cy + 0.8f * u)
                path.lineTo(cx - 1.8f * u, cy - 1.1f * u)
                path.close()
                canvas.drawPath(path, stroke)
            }
            "cryptolab" -> {
                rect.set(cx - 1.5f * u, cy - 0.2f * u, cx + 1.5f * u, cy + 1.9f * u)
                canvas.drawRoundRect(rect, 0.35f * u, 0.35f * u, stroke)
                rect.set(cx - 0.9f * u, cy - 1.8f * u, cx + 0.9f * u, cy + 0.2f * u)
                canvas.drawArc(rect, 180f, 180f, false, stroke)
            }
            "clock" -> {
                canvas.drawCircle(cx, cy, 2f * u, stroke)
                canvas.drawLine(cx, cy, cx, cy - 1.1f * u, stroke)
                canvas.drawLine(cx, cy, cx + 0.9f * u, cy + 0.5f * u, stroke)
            }
            "calc" -> {
                rect.set(cx - 1.6f * u, cy - 1.9f * u, cx + 1.6f * u, cy + 1.9f * u)
                canvas.drawRoundRect(rect, 0.35f * u, 0.35f * u, stroke)
                canvas.drawLine(cx - 0.7f * u, cy - 0.9f * u, cx + 0.7f * u, cy - 0.9f * u, stroke)
                canvas.drawCircle(cx - 0.5f * u, cy + 0.7f * u, 0.3f * u, fill)
                canvas.drawCircle(cx + 0.5f * u, cy + 0.7f * u, 0.3f * u, fill)
            }
            else -> {
                canvas.drawCircle(cx, cy, 1.3f * u, stroke)
                canvas.drawCircle(cx, cy, 0.4f * u, fill)
            }
        }
    }
}

/** Smooth horizontal pill gauge for Wear OS monitor cards. */
class WatchBarView(context: Context) : View(context) {
    var percent: Int = 0
        set(value) { field = value.coerceIn(0, 100); invalidate() }
    var barColor: Int = Color.parseColor("#367BF0")
        set(value) { field = value; invalidate() }
    var trackColor: Int = Color.parseColor("#2A2F3A")
        set(value) { field = value; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        paint.color = trackColor
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, paint)
        val fw = (w * percent) / 100f
        if (fw > 0f) {
            paint.color = barColor
            rect.set(0f, 0f, fw.coerceAtLeast(h), h)
            canvas.drawRoundRect(rect, r, r, paint)
        }
    }
}
