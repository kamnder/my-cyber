package com.kamnder.mycyber

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Native vector-style neon icon with a restrained colored halo. */
class GlowIconView(context: Context, private val kind: String, tint: Int? = null) : View(context) {
    private val color = tint ?: when {
        kind.startsWith("drink") -> listOf(
            Color.rgb(45, 190, 255), Color.rgb(255, 104, 130), Color.rgb(255, 177, 74),
            Color.rgb(82, 220, 160), Color.rgb(174, 125, 255), Color.rgb(255, 128, 205)
        )[kind.substringAfter("_", "0").toIntOrNull()?.mod(6) ?: 0]
        kind.startsWith("timer_") -> when (kind.substringAfter("_")) {
            "15" -> Color.rgb(35, 235, 172)
            "30" -> Color.rgb(55, 133, 255)
            "60" -> Color.rgb(160, 105, 255)
            else -> Color.rgb(255, 177, 74)
        }
        kind == "drink" -> Color.rgb(45, 166, 255)
        kind == "single" -> Color.rgb(35, 235, 172)
        kind == "multi" -> Color.rgb(160, 105, 255)
        kind == "open" -> Color.rgb(255, 177, 74)
        kind == "device" -> Color.rgb(166, 105, 255)
        kind == "timer" || kind == "session" || kind == "home" -> Color.rgb(35, 235, 172)
        kind == "invoice" || kind == "history" -> Color.rgb(255, 190, 72)
        kind == "stats" -> Color.rgb(255, 92, 180)
        else -> Color.rgb(178, 190, 220)
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = this@GlowIconView.color
    }
    private val path = Path()
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = minOf(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val unit = s / 64f
        canvas.save()
        canvas.translate(cx - 32f * unit, cy - 32f * unit)
        canvas.scale(unit, unit)
        paint.strokeWidth = 3.1f
        paint.style = Paint.Style.STROKE
        paint.setShadowLayer(10f, 0f, 0f, color)
        drawSymbol(canvas)
        paint.clearShadowLayer()
        paint.color = Color.argb(95, 255, 255, 255)
        paint.strokeWidth = 1.1f
        drawSymbol(canvas)
        canvas.restore()
    }

    private fun drawSymbol(c: Canvas) {
        when {
            kind.startsWith("drink") -> {
                path.reset(); path.moveTo(24f, 12f); path.lineTo(40f, 12f); path.lineTo(38f, 22f)
                path.lineTo(43f, 27f); path.lineTo(43f, 52f); path.quadTo(43f, 56f, 39f, 56f)
                path.lineTo(25f, 56f); path.quadTo(21f, 56f, 21f, 52f); path.lineTo(21f, 27f)
                path.lineTo(26f, 22f); path.close(); c.drawPath(path, paint)
                c.drawLine(22f, 36f, 42f, 36f, paint)
                c.drawCircle(28f, 31f, 1.5f, paint); c.drawCircle(34f, 28f, 1.5f, paint)
                c.drawCircle(38f, 32f, 1.5f, paint)
            }
            kind == "single" -> {
                c.drawCircle(32f, 20f, 9f, paint)
                rect.set(17f, 34f, 47f, 58f); c.drawRoundRect(rect, 12f, 12f, paint)
            }
            kind == "multi" -> {
                c.drawCircle(22f, 21f, 7f, paint); c.drawCircle(42f, 21f, 7f, paint)
                rect.set(8f, 35f, 36f, 57f); c.drawRoundRect(rect, 10f, 10f, paint)
                rect.set(28f, 35f, 56f, 57f); c.drawRoundRect(rect, 10f, 10f, paint)
            }
            kind == "open" -> {
                path.reset(); path.moveTo(8f, 32f); path.cubicTo(18f, 12f, 25f, 12f, 32f, 32f)
                path.cubicTo(39f, 52f, 46f, 52f, 56f, 32f); path.cubicTo(46f, 12f, 39f, 12f, 32f, 32f)
                path.cubicTo(25f, 52f, 18f, 52f, 8f, 32f); c.drawPath(path, paint)
            }
            kind == "device" -> {
                rect.set(9f, 13f, 55f, 48f); c.drawRoundRect(rect, 6f, 6f, paint)
                c.drawLine(21f, 55f, 43f, 55f, paint); c.drawLine(32f, 48f, 32f, 55f, paint)
                c.drawCircle(46f, 20f, 2f, paint)
            }
            kind in setOf("timer", "session", "home") -> {
                c.drawCircle(32f, 32f, 22f, paint)
                c.drawLine(32f, 32f, 32f, 17f, paint)
                c.drawLine(32f, 32f, 44f, 38f, paint)
                c.drawLine(24f, 6f, 40f, 6f, paint)
            }
            kind in setOf("timer_15", "timer_30", "timer_60", "timer_120") -> {
                c.drawCircle(32f, 32f, 22f, paint)
                c.drawLine(32f, 32f, 32f, 17f, paint)
                c.drawLine(32f, 32f, 44f, 38f, paint)
                c.drawLine(24f, 6f, 40f, 6f, paint)
                c.drawCircle(32f, 32f, 3f, paint)
            }
            kind in setOf("invoice", "history") -> {
                path.reset(); path.moveTo(17f, 9f); path.lineTo(42f, 9f); path.lineTo(49f, 16f)
                path.lineTo(49f, 55f); path.lineTo(17f, 55f); path.close(); c.drawPath(path, paint)
                c.drawLine(41f, 10f, 41f, 18f, paint); c.drawLine(41f, 18f, 48f, 18f, paint)
                c.drawLine(24f, 28f, 42f, 28f, paint); c.drawLine(24f, 36f, 42f, 36f, paint)
                c.drawLine(24f, 44f, 37f, 44f, paint)
            }
            kind == "stats" -> {
                c.drawLine(12f, 54f, 54f, 54f, paint)
                rect.set(16f, 34f, 24f, 54f); c.drawRoundRect(rect, 2f, 2f, paint)
                rect.set(28f, 23f, 36f, 54f); c.drawRoundRect(rect, 2f, 2f, paint)
                rect.set(40f, 12f, 48f, 54f); c.drawRoundRect(rect, 2f, 2f, paint)
            }
            else -> {
                c.drawCircle(32f, 32f, 20f, paint)
                c.drawCircle(32f, 32f, 7f, paint)
            }
        }
    }
}
