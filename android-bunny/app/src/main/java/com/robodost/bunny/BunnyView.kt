package com.robodost.bunny

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.OvershootInterpolator
import kotlin.math.sin

class BunnyView(context: Context) : View(context) {
    enum class Mood { IDLE, LISTENING, THINKING, TALKING, HAPPY, ERROR }

    private var mood: Mood = Mood.IDLE
    private var blinking = false
    private var mouthPhase = 0f
    private var hopOffset = 0f
    private var earWiggle = 0f
    private var pulseScale = 0f

    private val handler = Handler(Looper.getMainLooper())

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0D1829")
        style = Paint.Style.FILL
    }
    private val earInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#18324F")
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val earRect = RectF()
    private val faceRect = RectF()
    private val mouthRect = RectF()

    private val animRunnable = object : Runnable {
        override fun run() {
            val t = System.currentTimeMillis()
            if (mood == Mood.TALKING) {
                mouthPhase = ((sin(t / 70.0) + 1.0) / 2.0).toFloat()
                earWiggle = (sin(t / 130.0) * 6f).toFloat()
            } else if (mood == Mood.LISTENING) {
                pulseScale = ((t % 1200L) / 1200f)
                earWiggle = (sin(t / 180.0) * 8f).toFloat()
            } else if (mood == Mood.THINKING) {
                earWiggle = (sin(t / 320.0) * 4f).toFloat()
                pulseScale = ((sin(t / 250.0) + 1.0) / 2.0).toFloat()
            } else if (mood == Mood.HAPPY) {
                earWiggle = (sin(t / 110.0) * 9f).toFloat()
            } else {
                earWiggle *= 0.85f
                pulseScale = 0f
            }
            invalidate()
            handler.postDelayed(this, 33L)
        }
    }

    private val blinkRunnable = object : Runnable {
        override fun run() {
            if (mood != Mood.HAPPY) {
                blinking = true
                invalidate()
                handler.postDelayed({
                    blinking = false
                    invalidate()
                }, 135L)
            }
            handler.postDelayed(this, 2600L + (Math.random() * 2400L).toLong())
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.post(animRunnable)
        handler.postDelayed(blinkRunnable, 2000L)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacksAndMessages(null)
    }

    fun setMood(newMood: Mood) {
        mood = newMood
        invalidate()
    }

    fun triggerHop() {
        ValueAnimator.ofFloat(0f, -18f, 0f).apply {
            duration = 420L
            interpolator = OvershootInterpolator(2.2f)
            addUpdateListener {
                hopOffset = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun accentColor(): Int = when (mood) {
        Mood.IDLE -> Color.parseColor("#00F0FF")
        Mood.LISTENING -> Color.parseColor("#22F59E")
        Mood.THINKING -> Color.parseColor("#FBBF24")
        Mood.TALKING -> Color.parseColor("#38E8FF")
        Mood.HAPPY -> Color.parseColor("#67E8F9")
        Mood.ERROR -> Color.parseColor("#FB7185")
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val accent = accentColor()
        val strokeW = (w * 0.048f).coerceAtLeast(3f)

        canvas.save()
        canvas.translate(0f, hopOffset * (h / 100f))

        val cx = w / 2f
        val headCy = h * 0.62f
        val headRx = w * 0.37f
        val headRy = h * 0.30f

        // Listening pulse halo
        if (mood == Mood.LISTENING) {
            strokePaint.color = accent
            strokePaint.alpha = ((1f - pulseScale) * 180).toInt()
            strokePaint.strokeWidth = strokeW * 0.9f
            canvas.drawCircle(cx, headCy, headRx * (1.02f + pulseScale * 0.32f), strokePaint)
            strokePaint.alpha = 255
        }

        // Glow behind head
        fillPaint.color = accent
        fillPaint.alpha = 40
        canvas.drawOval(
            cx - headRx - strokeW * 1.4f,
            headCy - headRy - strokeW * 1.4f,
            cx + headRx + strokeW * 1.4f,
            headCy + headRy + strokeW * 1.4f,
            fillPaint
        )
        fillPaint.alpha = 255

        // Left & Right cute bunny ears
        val earW = w * 0.16f
        val earH = h * 0.36f
        drawEar(canvas, cx - w * 0.17f, headCy - headRy * 0.55f, earW, earH, -10f - earWiggle, accent, strokeW)
        drawEar(canvas, cx + w * 0.17f, headCy - headRy * 0.55f, earW, earH, 10f + earWiggle, accent, strokeW)

        // Head body
        faceRect.set(cx - headRx, headCy - headRy, cx + headRx, headCy + headRy)
        canvas.drawOval(faceRect, bgPaint)
        strokePaint.color = accent
        strokePaint.strokeWidth = strokeW
        canvas.drawOval(faceRect, strokePaint)

        // Eyes
        val eyeY = headCy - headRy * 0.10f
        val eyeOffsetX = headRx * 0.42f
        val eyeR = headRx * 0.21f
        val lookX = if (mood == Mood.THINKING) (pulseScale - 0.5f) * eyeR * 0.7f else 0f
        val lookY = if (mood == Mood.THINKING) -eyeR * 0.3f else 0f

        drawEye(canvas, cx - eyeOffsetX + lookX, eyeY + lookY, eyeR, accent, strokeW)
        drawEye(canvas, cx + eyeOffsetX + lookX, eyeY + lookY, eyeR, accent, strokeW)

        // Mouth
        val mouthY = headCy + headRy * 0.40f
        strokePaint.color = accent
        strokePaint.strokeWidth = strokeW * 0.9f
        when (mood) {
            Mood.TALKING -> {
                val mh = headRy * (0.14f + mouthPhase * 0.22f)
                val mw = headRx * 0.30f
                mouthRect.set(cx - mw, mouthY - mh / 2f, cx + mw, mouthY + mh / 2f)
                fillPaint.color = accent
                fillPaint.alpha = 85
                canvas.drawRoundRect(mouthRect, mw, mw, fillPaint)
                fillPaint.alpha = 255
                canvas.drawRoundRect(mouthRect, mw, mw, strokePaint)
            }
            Mood.LISTENING -> {
                val r = headRy * 0.14f
                fillPaint.color = accent
                fillPaint.alpha = 70
                canvas.drawCircle(cx, mouthY, r, fillPaint)
                fillPaint.alpha = 255
                canvas.drawCircle(cx, mouthY, r, strokePaint)
            }
            Mood.HAPPY -> {
                mouthRect.set(cx - headRx * 0.32f, mouthY - headRy * 0.18f, cx + headRx * 0.32f, mouthY + headRy * 0.24f)
                canvas.drawArc(mouthRect, 15f, 150f, false, strokePaint)
            }
            Mood.THINKING -> {
                canvas.drawLine(cx - headRx * 0.18f, mouthY, cx + headRx * 0.18f, mouthY, strokePaint)
            }
            Mood.ERROR -> {
                mouthRect.set(cx - headRx * 0.22f, mouthY, cx + headRx * 0.22f, mouthY + headRy * 0.22f)
                canvas.drawArc(mouthRect, 200f, 140f, false, strokePaint)
            }
            Mood.IDLE -> {
                mouthRect.set(cx - headRx * 0.24f, mouthY - headRy * 0.12f, cx + headRx * 0.24f, mouthY + headRy * 0.14f)
                canvas.drawArc(mouthRect, 20f, 140f, false, strokePaint)
            }
        }

        canvas.restore()
    }

    private fun drawEar(
        canvas: Canvas,
        pivotX: Float,
        pivotY: Float,
        earW: Float,
        earH: Float,
        angle: Float,
        accent: Int,
        strokeW: Float
    ) {
        canvas.save()
        canvas.rotate(angle, pivotX, pivotY)
        earRect.set(pivotX - earW / 2f, pivotY - earH, pivotX + earW / 2f, pivotY + earH * 0.2f)
        canvas.drawRoundRect(earRect, earW / 2f, earW / 2f, bgPaint)
        strokePaint.color = accent
        strokePaint.strokeWidth = strokeW * 0.9f
        canvas.drawRoundRect(earRect, earW / 2f, earW / 2f, strokePaint)
        earRect.inset(earW * 0.28f, earH * 0.18f)
        canvas.drawRoundRect(earRect, earW / 3f, earW / 3f, earInnerPaint)
        canvas.restore()
    }

    private fun drawEye(
        canvas: Canvas,
        ex: Float,
        ey: Float,
        r: Float,
        accent: Int,
        strokeW: Float
    ) {
        if (blinking) {
            strokePaint.color = accent
            strokePaint.strokeWidth = strokeW
            canvas.drawLine(ex - r, ey, ex + r, ey, strokePaint)
            return
        }
        if (mood == Mood.HAPPY) {
            strokePaint.color = accent
            strokePaint.strokeWidth = strokeW
            val rect = RectF(ex - r, ey - r * 0.6f, ex + r, ey + r * 0.9f)
            canvas.drawArc(rect, 200f, 140f, false, strokePaint)
            return
        }
        fillPaint.color = accent
        canvas.drawCircle(ex, ey, r, fillPaint)
        canvas.drawCircle(ex - r * 0.30f, ey - r * 0.30f, r * 0.32f, whitePaint)
    }
}
