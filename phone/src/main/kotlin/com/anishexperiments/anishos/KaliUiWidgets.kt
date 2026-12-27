package com.anishexperiments.anishos

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/**
 * Sovereign OS obsidian backdrop with subtle ambient aqua-teal glow matching
 * the user's ANISH_OS reference screenshots.
 */
class KaliWallpaperView(context: Context) : View(context) {
    var lightMode: Boolean = false
        set(value) { field = value; invalidate() }
    var accentColor: Int = Color.parseColor("#5EF2E8")
        set(value) { field = value; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (lightMode) {
            canvas.drawColor(Color.parseColor("#F1F5F8"))
            return
        }
        canvas.drawColor(Color.parseColor("#0F1419"))
        p.shader = RadialGradient(
            w * 0.25f, h * 0.12f, maxOf(w, h) * 0.72f,
            Color.argb(30, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(
            w * 0.85f, h * 0.88f, maxOf(w, h) * 0.6f,
            Color.argb(18, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
    }
}

/**
 * Crisp minimalist vector icons matching the ANISH_OS Sovereign Modules + System apps.
 */
class OsIconView(
    context: Context,
    private val appId: String,
    private val bgColor: Int,
    private val fgColor: Int
) : View(context) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = bgColor }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = fgColor
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = fgColor }
    private val rect = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = minOf(width, height).toFloat()
        if (s <= 0f) return
        val ox = (width - s) / 2f; val oy = (height - s) / 2f
        if (bgColor != Color.TRANSPARENT) {
            rect.set(ox, oy, ox + s, oy + s)
            canvas.drawRoundRect(rect, s * 0.24f, s * 0.24f, bgPaint)
        }
        stroke.strokeWidth = (s * 0.078f).coerceAtLeast(1.8f)
        val cx = ox + s * 0.5f; val cy = oy + s * 0.5f
        val u = s * 0.115f

        when (appId) {
            "dashboard", "home" -> {
                rect.set(cx - 2.1f * u, cy - 2.1f * u, cx - 0.3f * u, cy - 0.3f * u); canvas.drawRoundRect(rect, 0.3f * u, 0.3f * u, stroke)
                rect.set(cx + 0.3f * u, cy - 2.1f * u, cx + 2.1f * u, cy - 0.3f * u); canvas.drawRoundRect(rect, 0.3f * u, 0.3f * u, stroke)
                rect.set(cx - 2.1f * u, cy + 0.3f * u, cx - 0.3f * u, cy + 2.1f * u); canvas.drawRoundRect(rect, 0.3f * u, 0.3f * u, stroke)
                rect.set(cx + 0.3f * u, cy + 0.3f * u, cx + 2.1f * u, cy + 2.1f * u); canvas.drawRoundRect(rect, 0.3f * u, 0.3f * u, stroke)
            }
            "cockpit" -> {
                rect.set(cx - 2.2f * u, cy - 1.8f * u, cx + 2.2f * u, cy + 1.8f * u); canvas.drawRoundRect(rect, 0.35f * u, 0.35f * u, stroke)
                canvas.drawLine(cx - 2.2f * u, cy - 0.6f * u, cx + 2.2f * u, cy - 0.6f * u, stroke)
                canvas.drawLine(cx - 0.5f * u, cy - 0.6f * u, cx - 0.5f * u, cy + 1.8f * u, stroke)
            }
            "habits" -> {
                path.reset()
                path.moveTo(cx - 2.3f * u, cy)
                path.lineTo(cx - 1f * u, cy)
                path.lineTo(cx - 0.3f * u, cy - 1.8f * u)
                path.lineTo(cx + 0.5f * u, cy + 1.8f * u)
                path.lineTo(cx + 1.2f * u, cy)
                path.lineTo(cx + 2.3f * u, cy)
                canvas.drawPath(path, stroke)
            }
            "goals" -> {
                canvas.drawCircle(cx, cy, 2.2f * u, stroke)
                canvas.drawCircle(cx, cy, 1.1f * u, stroke)
                canvas.drawCircle(cx, cy, 0.35f * u, fill)
            }
            "missions" -> {
                path.reset()
                path.moveTo(cx + 0.4f * u, cy - 2.3f * u)
                path.lineTo(cx - 1.4f * u, cy + 0.2f * u)
                path.lineTo(cx + 0.1f * u, cy + 0.2f * u)
                path.lineTo(cx - 0.4f * u, cy + 2.3f * u)
                path.lineTo(cx + 1.4f * u, cy - 0.2f * u)
                path.lineTo(cx - 0.1f * u, cy - 0.2f * u)
                path.close()
                canvas.drawPath(path, stroke)
            }
            "projects" -> {
                rect.set(cx - 2.1f * u, cy - 1.2f * u, cx + 2.1f * u, cy + 2f * u); canvas.drawRoundRect(rect, 0.35f * u, 0.35f * u, stroke)
                rect.set(cx - 0.8f * u, cy - 2.1f * u, cx + 0.8f * u, cy - 1.2f * u); canvas.drawRect(rect, stroke)
            }
            "knowledge" -> {
                rect.set(cx - 2f * u, cy - 1.8f * u, cx, cy + 1.9f * u); canvas.drawRect(rect, stroke)
                rect.set(cx, cy - 1.8f * u, cx + 2f * u, cy + 1.9f * u); canvas.drawRect(rect, stroke)
            }
            "reflections" -> {
                canvas.drawCircle(cx, cy, 1.9f * u, stroke)
                canvas.drawLine(cx, cy - 1.9f * u, cx, cy + 1.9f * u, stroke)
            }
            "finances" -> {
                rect.set(cx - 2.1f * u, cy - 1.5f * u, cx + 2.1f * u, cy + 1.7f * u); canvas.drawRoundRect(rect, 0.35f * u, 0.35f * u, stroke)
                canvas.drawCircle(cx + 1f * u, cy + 0.1f * u, 0.35f * u, fill)
            }
            "analytics", "sysmon" -> {
                canvas.drawLine(cx - 1.8f * u, cy + 1.9f * u, cx - 1.8f * u, cy - 0.2f * u, stroke)
                canvas.drawLine(cx, cy + 1.9f * u, cx, cy - 1.9f * u, stroke)
                canvas.drawLine(cx + 1.8f * u, cy + 1.9f * u, cx + 1.8f * u, cy - 0.9f * u, stroke)
            }
            "terminal" -> {
                path.reset()
                path.moveTo(cx - 2.1f * u, cy - 1.3f * u); path.lineTo(cx - 0.4f * u, cy); path.lineTo(cx - 2.1f * u, cy + 1.3f * u)
                canvas.drawPath(path, stroke)
                canvas.drawLine(cx + 0.3f * u, cy + 1.3f * u, cx + 2.1f * u, cy + 1.3f * u, stroke)
            }
            "files" -> {
                path.reset()
                path.moveTo(cx - 2.2f * u, cy - 1.5f * u); path.lineTo(cx - 0.5f * u, cy - 1.5f * u)
                path.lineTo(cx + 0.1f * u, cy - 0.8f * u); path.lineTo(cx + 2.2f * u, cy - 0.8f * u)
                path.lineTo(cx + 2.2f * u, cy + 1.8f * u); path.lineTo(cx - 2.2f * u, cy + 1.8f * u); path.close()
                canvas.drawPath(path, stroke)
            }
            "trash" -> {
                canvas.drawLine(cx - 2f * u, cy - 1.2f * u, cx + 2f * u, cy - 1.2f * u, stroke)
                rect.set(cx - 1.4f * u, cy - 1.1f * u, cx + 1.4f * u, cy + 2f * u); canvas.drawRoundRect(rect, 0.3f * u, 0.3f * u, stroke)
            }
            "gallery" -> {
                rect.set(cx - 2.1f * u, cy - 1.7f * u, cx + 2.1f * u, cy + 1.7f * u); canvas.drawRoundRect(rect, 0.35f * u, 0.35f * u, stroke)
                canvas.drawCircle(cx - 0.9f * u, cy - 0.5f * u, 0.4f * u, fill)
                canvas.drawLine(cx - 1.7f * u, cy + 1.3f * u, cx + 0.2f * u, cy + 0.1f * u, stroke)
                canvas.drawLine(cx + 0.2f * u, cy + 0.1f * u, cx + 1.8f * u, cy + 1.3f * u, stroke)
            }
            "browser" -> {
                canvas.drawCircle(cx, cy, 2.1f * u, stroke)
                canvas.drawLine(cx - 2.1f * u, cy, cx + 2.1f * u, cy, stroke)
                rect.set(cx - 1f * u, cy - 2.1f * u, cx + 1f * u, cy + 2.1f * u); canvas.drawOval(rect, stroke)
            }
            "notes", "editor" -> {
                rect.set(cx - 1.8f * u, cy - 2.1f * u, cx + 1.8f * u, cy + 2.1f * u); canvas.drawRoundRect(rect, 0.3f * u, 0.3f * u, stroke)
                canvas.drawLine(cx - 0.9f * u, cy - 0.8f * u, cx + 0.9f * u, cy - 0.8f * u, stroke)
                canvas.drawLine(cx - 0.9f * u, cy + 0.2f * u, cx + 0.9f * u, cy + 0.2f * u, stroke)
            }
            "warn" -> {
                path.reset()
                path.moveTo(cx, cy - 2.1f * u); path.lineTo(cx + 2.2f * u, cy + 1.9f * u); path.lineTo(cx - 2.2f * u, cy + 1.9f * u); path.close()
                canvas.drawPath(path, stroke)
                canvas.drawLine(cx, cy - 0.6f * u, cx, cy + 0.7f * u, stroke)
                canvas.drawCircle(cx, cy + 1.3f * u, 0.25f * u, fill)
            }
            "netprobe" -> {
                canvas.drawCircle(cx, cy, 2.1f * u, stroke); canvas.drawCircle(cx, cy, 1f * u, stroke)
                canvas.drawLine(cx, cy, cx + 1.7f * u, cy - 1.3f * u, stroke)
            }
            "vulnaudit" -> {
                path.reset()
                path.moveTo(cx, cy - 2.2f * u); path.lineTo(cx + 1.9f * u, cy - 1.2f * u); path.lineTo(cx + 1.5f * u, cy + 0.8f * u)
                path.lineTo(cx, cy + 2.2f * u); path.lineTo(cx - 1.5f * u, cy + 0.8f * u); path.lineTo(cx - 1.9f * u, cy - 1.2f * u); path.close()
                canvas.drawPath(path, stroke)
            }
            "cryptolab" -> {
                rect.set(cx - 1.6f * u, cy - 0.2f * u, cx + 1.6f * u, cy + 2f * u); canvas.drawRoundRect(rect, 0.35f * u, 0.35f * u, stroke)
                rect.set(cx - 1f * u, cy - 2f * u, cx + 1f * u, cy + 0.2f * u); canvas.drawArc(rect, 180f, 180f, false, stroke)
            }
            "watchctrl" -> {
                rect.set(cx - 1.4f * u, cy - 1.6f * u, cx + 1.4f * u, cy + 1.6f * u); canvas.drawRoundRect(rect, 0.6f * u, 0.6f * u, stroke)
                canvas.drawLine(cx - 0.7f * u, cy - 2.3f * u, cx + 0.7f * u, cy - 2.3f * u, stroke)
                canvas.drawLine(cx - 0.7f * u, cy + 2.3f * u, cx + 0.7f * u, cy + 2.3f * u, stroke)
            }
            "calc" -> {
                rect.set(cx - 1.7f * u, cy - 2f * u, cx + 1.7f * u, cy + 2f * u); canvas.drawRoundRect(rect, 0.3f * u, 0.3f * u, stroke)
                canvas.drawLine(cx - 0.8f * u, cy - 1f * u, cx + 0.8f * u, cy - 1f * u, stroke)
                canvas.drawCircle(cx - 0.6f * u, cy + 0.5f * u, 0.3f * u, fill)
                canvas.drawCircle(cx + 0.6f * u, cy + 0.5f * u, 0.3f * u, fill)
            }
            "clock" -> {
                canvas.drawCircle(cx, cy, 2.1f * u, stroke)
                canvas.drawLine(cx, cy, cx, cy - 1.2f * u, stroke)
                canvas.drawLine(cx, cy, cx + 1f * u, cy + 0.5f * u, stroke)
            }
            else -> {
                canvas.drawCircle(cx, cy, 1.3f * u, stroke)
                for (i in 0 until 6) {
                    val a = Math.toRadians(i * 60.0)
                    val dx = kotlin.math.cos(a).toFloat(); val dy = kotlin.math.sin(a).toFloat()
                    canvas.drawLine(cx + dx * 1.4f * u, cy + dy * 1.4f * u, cx + dx * 2.2f * u, cy + dy * 2.2f * u, stroke)
                }
            }
        }
    }
}

/** Smooth aqua-teal rounded progress bar matching Active Goals in ANISH_OS screenshots. */
class BarGaugeView(context: Context) : View(context) {
    var percent: Int = 0
        set(value) { field = value.coerceIn(0, 100); invalidate() }
    var barColor: Int = Color.parseColor("#5EF2E8")
        set(value) { field = value; invalidate() }
    var trackColor: Int = Color.parseColor("#243038")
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
