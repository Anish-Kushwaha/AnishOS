package com.anishexperiments.anishos

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/**
 * Minimalist Kali-Dark flat vector app icon rendered on Canvas.
 * Replaces ASCII bracket labels with crisp modern desktop squircle icons.
 */
class OsIconView(
    context: Context,
    private val appId: String,
    private val bgColor: Int,
    private val fgColor: Int
) : View(context) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = bgColor }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = fgColor
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = fgColor }
    private val rect = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = minOf(width, height).toFloat()
        if (s <= 0f) return
        val ox = (width - s) / 2f
        val oy = (height - s) / 2f
        rect.set(ox, oy, ox + s, oy + s)
        canvas.drawRoundRect(rect, s * 0.24f, s * 0.24f, bgPaint)

        strokePaint.strokeWidth = (s * 0.065f).coerceAtLeast(2f)
        val cx = ox + s * 0.5f
        val cy = oy + s * 0.5f
        val u = s * 0.1f

        when (appId) {
            "terminal" -> {
                path.reset()
                path.moveTo(cx - 2.3f * u, cy - 1.5f * u)
                path.lineTo(cx - 0.5f * u, cy)
                path.lineTo(cx - 2.3f * u, cy + 1.5f * u)
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(cx + 0.3f * u, cy + 1.5f * u, cx + 2.3f * u, cy + 1.5f * u, strokePaint)
            }
            "sysmon" -> {
                val b = cy + 2f * u
                canvas.drawLine(cx - 2f * u, b, cx - 2f * u, cy - 0.3f * u, strokePaint)
                canvas.drawLine(cx, b, cx, cy - 2f * u, strokePaint)
                canvas.drawLine(cx + 2f * u, b, cx + 2f * u, cy - 1.1f * u, strokePaint)
            }
            "files" -> {
                path.reset()
                path.moveTo(cx - 2.4f * u, cy - 1.6f * u)
                path.lineTo(cx - 0.6f * u, cy - 1.6f * u)
                path.lineTo(cx + 0.1f * u, cy - 0.9f * u)
                path.lineTo(cx + 2.4f * u, cy - 0.9f * u)
                path.lineTo(cx + 2.4f * u, cy + 1.9f * u)
                path.lineTo(cx - 2.4f * u, cy + 1.9f * u)
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            "trash" -> {
                canvas.drawLine(cx - 2.1f * u, cy - 1.3f * u, cx + 2.1f * u, cy - 1.3f * u, strokePaint)
                canvas.drawLine(cx - 0.8f * u, cy - 2f * u, cx + 0.8f * u, cy - 2f * u, strokePaint)
                rect.set(cx - 1.5f * u, cy - 1.2f * u, cx + 1.5f * u, cy + 2.1f * u)
                canvas.drawRoundRect(rect, 0.3f * u, 0.3f * u, strokePaint)
                canvas.drawLine(cx - 0.5f * u, cy - 0.3f * u, cx - 0.5f * u, cy + 1.2f * u, strokePaint)
                canvas.drawLine(cx + 0.5f * u, cy - 0.3f * u, cx + 0.5f * u, cy + 1.2f * u, strokePaint)
            }
            "gallery" -> {
                rect.set(cx - 2.3f * u, cy - 1.8f * u, cx + 2.3f * u, cy + 1.8f * u)
                canvas.drawRoundRect(rect, 0.4f * u, 0.4f * u, strokePaint)
                canvas.drawCircle(cx - 1f * u, cy - 0.6f * u, 0.45f * u, fillPaint)
                path.reset()
                path.moveTo(cx - 2f * u, cy + 1.5f * u)
                path.lineTo(cx - 0.4f * u, cy + 0.1f * u)
                path.lineTo(cx + 0.6f * u, cy + 1f * u)
                path.lineTo(cx + 1.4f * u, cy + 0.2f * u)
                path.lineTo(cx + 2.1f * u, cy + 1.5f * u)
                canvas.drawPath(path, strokePaint)
            }
            "browser" -> {
                canvas.drawCircle(cx, cy, 2.2f * u, strokePaint)
                canvas.drawLine(cx - 2.2f * u, cy, cx + 2.2f * u, cy, strokePaint)
                rect.set(cx - 1.1f * u, cy - 2.2f * u, cx + 1.1f * u, cy + 2.2f * u)
                canvas.drawOval(rect, strokePaint)
            }
            "editor" -> {
                path.reset()
                path.moveTo(cx - 1.8f * u, cy + 1.8f * u)
                path.lineTo(cx + 1.2f * u, cy - 1.8f * u)
                path.lineTo(cx + 2.1f * u, cy - 0.9f * u)
                path.lineTo(cx - 0.9f * u, cy + 2.1f * u)
                path.close()
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(cx - 2.2f * u, cy + 2.3f * u, cx + 2.2f * u, cy + 2.3f * u, strokePaint)
            }
            "notes" -> {
                rect.set(cx - 1.9f * u, cy - 2.2f * u, cx + 1.9f * u, cy + 2.2f * u)
                canvas.drawRoundRect(rect, 0.35f * u, 0.35f * u, strokePaint)
                canvas.drawLine(cx - 1f * u, cy - 0.9f * u, cx + 1f * u, cy - 0.9f * u, strokePaint)
                canvas.drawLine(cx - 1f * u, cy + 0.1f * u, cx + 1f * u, cy + 0.1f * u, strokePaint)
                canvas.drawLine(cx - 1f * u, cy + 1.1f * u, cx + 0.4f * u, cy + 1.1f * u, strokePaint)
            }
            "calc" -> {
                rect.set(cx - 1.9f * u, cy - 2.2f * u, cx + 1.9f * u, cy + 2.2f * u)
                canvas.drawRoundRect(rect, 0.35f * u, 0.35f * u, strokePaint)
                canvas.drawLine(cx - 0.9f * u, cy - 1.2f * u, cx + 0.9f * u, cy - 1.2f * u, strokePaint)
                canvas.drawCircle(cx - 0.7f * u, cy + 0.2f * u, 0.32f * u, fillPaint)
                canvas.drawCircle(cx + 0.7f * u, cy + 0.2f * u, 0.32f * u, fillPaint)
                canvas.drawCircle(cx - 0.7f * u, cy + 1.3f * u, 0.32f * u, fillPaint)
                canvas.drawCircle(cx + 0.7f * u, cy + 1.3f * u, 0.32f * u, fillPaint)
            }
            "clock" -> {
                canvas.drawCircle(cx, cy, 2.2f * u, strokePaint)
                canvas.drawLine(cx, cy, cx, cy - 1.2f * u, strokePaint)
                canvas.drawLine(cx, cy, cx + 1.1f * u, cy + 0.6f * u, strokePaint)
            }
            "netprobe" -> {
                canvas.drawCircle(cx, cy, 2.2f * u, strokePaint)
                canvas.drawCircle(cx, cy, 1.1f * u, strokePaint)
                canvas.drawLine(cx, cy, cx + 1.8f * u, cy - 1.3f * u, strokePaint)
                canvas.drawCircle(cx, cy, 0.35f * u, fillPaint)
            }
            "vulnaudit" -> {
                path.reset()
                path.moveTo(cx, cy - 2.3f * u)
                path.lineTo(cx + 2f * u, cy - 1.3f * u)
                path.lineTo(cx + 1.7f * u, cy + 0.7f * u)
                path.lineTo(cx, cy + 2.3f * u)
                path.lineTo(cx - 1.7f * u, cy + 0.7f * u)
                path.lineTo(cx - 2f * u, cy - 1.3f * u)
                path.close()
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(cx - 0.7f * u, cy + 0.1f * u, cx - 0.1f * u, cy + 0.7f * u, strokePaint)
                canvas.drawLine(cx - 0.1f * u, cy + 0.7f * u, cx + 0.9f * u, cy - 0.6f * u, strokePaint)
            }
            "cryptolab" -> {
                rect.set(cx - 1.8f * u, cy - 0.3f * u, cx + 1.8f * u, cy + 2.2f * u)
                canvas.drawRoundRect(rect, 0.4f * u, 0.4f * u, strokePaint)
                rect.set(cx - 1.1f * u, cy - 2.1f * u, cx + 1.1f * u, cy + 0.3f * u)
                canvas.drawArc(rect, 180f, 180f, false, strokePaint)
            }
            "auditlog" -> {
                canvas.drawLine(cx - 1.9f * u, cy - 1.3f * u, cx + 2f * u, cy - 1.3f * u, strokePaint)
                canvas.drawLine(cx - 1.9f * u, cy, cx + 2f * u, cy, strokePaint)
                canvas.drawLine(cx - 1.9f * u, cy + 1.3f * u, cx + 1f * u, cy + 1.3f * u, strokePaint)
            }
            "watchctrl", "phone" -> {
                rect.set(cx - 1.5f * u, cy - 1.7f * u, cx + 1.5f * u, cy + 1.7f * u)
                canvas.drawRoundRect(rect, 0.7f * u, 0.7f * u, strokePaint)
                canvas.drawLine(cx - 0.8f * u, cy - 2.4f * u, cx + 0.8f * u, cy - 2.4f * u, strokePaint)
                canvas.drawLine(cx - 0.8f * u, cy + 2.4f * u, cx + 0.8f * u, cy + 2.4f * u, strokePaint)
            }
            "apkg" -> {
                path.reset()
                path.moveTo(cx, cy - 2.2f * u)
                path.lineTo(cx + 2.1f * u, cy - 1f * u)
                path.lineTo(cx + 2.1f * u, cy + 1f * u)
                path.lineTo(cx, cy + 2.2f * u)
                path.lineTo(cx - 2.1f * u, cy + 1f * u)
                path.lineTo(cx - 2.1f * u, cy - 1f * u)
                path.close()
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(cx, cy, cx, cy + 2.2f * u, strokePaint)
                canvas.drawLine(cx - 2.1f * u, cy - 1f * u, cx, cy, strokePaint)
                canvas.drawLine(cx + 2.1f * u, cy - 1f * u, cx, cy, strokePaint)
            }
            else -> { // settings / home
                canvas.drawCircle(cx, cy, 1.4f * u, strokePaint)
                for (i in 0 until 6) {
                    val a = Math.toRadians(i * 60.0)
                    val dx = kotlin.math.cos(a).toFloat()
                    val dy = kotlin.math.sin(a).toFloat()
                    canvas.drawLine(cx + dx * 1.5f * u, cy + dy * 1.5f * u, cx + dx * 2.3f * u, cy + dy * 2.3f * u, strokePaint)
                }
            }
        }
    }
}

/** Smooth modern rounded progress bar for Kali-Dark system monitors. */
class BarGaugeView(context: Context) : View(context) {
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
        val w = width.toFloat()
        val h = height.toFloat()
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

/** Subtle Kali Linux geometric wallpaper backdrop (matte slate, whisper-quiet angles). */
class KaliWallpaperView(context: Context) : View(context) {
    var lightMode: Boolean = false
        set(value) { field = value; invalidate() }
    var accentColor: Int = Color.parseColor("#367BF0")
        set(value) { field = value; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(if (lightMode) Color.parseColor("#F4F6F9") else Color.parseColor("#13161C"))

        // Subtle angular geometric planes echoing Kali Linux minimalist desktop wallpaper
        p.style = Paint.Style.FILL
        p.color = if (lightMode) Color.argb(14, 47, 111, 237) else Color.argb(26, 255, 255, 255)
        path.reset()
        path.moveTo(0f, h * 0.52f)
        path.lineTo(w * 0.62f, h * 0.16f)
        path.lineTo(w, h * 0.34f)
        path.lineTo(w, h)
        path.lineTo(0f, h)
        path.close()
        canvas.drawPath(path, p)

        p.color = Color.argb(if (lightMode) 18 else 22, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        path.reset()
        path.moveTo(w * 0.18f, h)
        path.lineTo(w * 0.78f, h * 0.32f)
        path.lineTo(w, h * 0.48f)
        path.lineTo(w, h)
        path.close()
        canvas.drawPath(path, p)

        // Hairline geometric crest accent
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * resources.displayMetrics.density
        p.color = Color.argb(if (lightMode) 35 else 48, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        canvas.drawLine(0f, h * 0.52f, w * 0.62f, h * 0.16f, p)
    }
}
