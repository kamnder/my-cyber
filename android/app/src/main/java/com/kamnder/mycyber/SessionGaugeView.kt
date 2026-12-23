package com.kamnder.mycyber

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** Native instrument-cluster style session dial. Drawn with Canvas; no WebView or image assets. */
class SessionGaugeView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    private val handler = Handler(Looper.getMainLooper())
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = dp(11f); strokeCap = Paint.Cap.ROUND
        color = 0xFF34465B.toInt()
    }
    private val progress = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = dp(11f); strokeCap = Paint.Cap.ROUND
        color = 0xFF23C7A5.toInt()
    }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF7890AA.toInt(); strokeWidth = dp(1.4f) }
    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFB14A.toInt(); strokeWidth = dp(2.4f); strokeCap = Paint.Cap.ROUND
    }
    private val hub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8BA99C.toInt() }
    private val mainText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF1F4F2.toInt(); textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val subText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9FB2C9.toInt(); textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private var startedAt = 0L
    private var endsAt: Long? = null
    private var deviceName = "لا توجد جلسة نشطة"
    private var totalDuration = 1L
    private var active = false
    private val bounds = RectF()
    private val ticker = object : Runnable {
        override fun run() { invalidate(); if (active) handler.postDelayed(this, 1000L) }
    }

    fun showSession(name: String?, start: Long?, end: Long?) {
        handler.removeCallbacks(ticker)
        deviceName = name ?: "جاهز لبدء جلسة"
        startedAt = start ?: 0L
        endsAt = end
        active = name != null && start != null
        totalDuration = if (start != null && end != null) (end - start).coerceAtLeast(1L) else 1L
        if (active) handler.post(ticker)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height * .53f
        val radius = minOf(width * .34f, height * .40f)
        bounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(bounds, 135f, 270f, false, track)

        val now = System.currentTimeMillis()
        val remaining = endsAt?.let { (it - now).coerceAtLeast(0L) }
        val fraction = if (!active) 0f else if (endsAt == null) .72f
            else (remaining!!.toFloat() / totalDuration).coerceIn(0f, 1f)
        canvas.drawArc(bounds, 135f, 270f * fraction, false, progress)

        for (i in 0..24) {
            val angle = Math.toRadians((135.0 + i * 11.25))
            val inner = radius - dp(if (i % 2 == 0) 17f else 12f)
            val outer = radius - dp(5f)
            canvas.drawLine(
                cx + cos(angle).toFloat() * inner, cy + sin(angle).toFloat() * inner,
                cx + cos(angle).toFloat() * outer, cy + sin(angle).toFloat() * outer, tick
            )
        }

        val needleAngle = Math.toRadians(135.0 + 270.0 * (1f - fraction))
        val needleLength = radius * .70f
        val path = Path().apply {
            moveTo(cx, cy)
            lineTo(cx + cos(needleAngle).toFloat() * needleLength,
                cy + sin(needleAngle).toFloat() * needleLength)
        }
        canvas.drawPath(path, needlePaint)
        canvas.drawCircle(cx, cy, dp(6f), hub)

        val elapsed = (now - startedAt).coerceAtLeast(0L)
        val timeText = when {
            !active -> "00:00"
            remaining == null -> String.format(Locale.US, "%02d:%02d:%02d",
                elapsed / 3_600_000L, (elapsed / 60_000L) % 60L, (elapsed / 1000L) % 60L)
            else -> String.format(Locale.US, "%02d:%02d", remaining / 60000L, (remaining / 1000L) % 60L)
        }
        mainText.textSize = dp(if (remaining == null && active) 22f else 31f)
        canvas.drawText(timeText, cx, cy + dp(48f), mainText)
        subText.textSize = dp(11f)
        canvas.drawText(if (!active) "مؤقّت الجلسة" else if (remaining == null) "الزمن المنقضي • OPEN" else "الوقت المتبقي",
            cx, cy + dp(69f), subText)
        mainText.textSize = dp(14f)
        canvas.drawText(deviceName.take(28), cx, height - dp(9f), mainText)
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density
}