package com.arczi.osiris

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.sin

class ReminderStageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    var scene: ReminderScene = ReminderScene.POT
        set(v) { field = v; invalidate() }
    var emoji: String = "🤯"
        set(v) { field = v; invalidate() }
    var urgency: ReminderUrgency = ReminderUrgency.IDLE
        set(v) { field = v; invalidate() }

    private var phase = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()
    private val animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
        duration = 1400L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (!animator.isStarted) animator.start() }
    override fun onDetachedFromWindow() { animator.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val intensity = when (urgency) { ReminderUrgency.IDLE -> 0.4f; ReminderUrgency.SOON -> 0.8f; ReminderUrgency.DUE -> 1.35f }
        val cx = w * 0.5f; val cy = h * 0.58f; val base = minOf(w, h)
        when (scene) {
            ReminderScene.POT, ReminderScene.KETTLE, ReminderScene.OVEN -> drawPot(canvas, cx, cy, base, intensity)
            ReminderScene.BURN, ReminderScene.CAR -> drawAlert(canvas, cx, cy, base, intensity)
            ReminderScene.DOG, ReminderScene.VET -> drawBounce(canvas, cx, cy, base, intensity)
            else -> drawEmoji(canvas, cx, cy, base, intensity)
        }
    }

    private fun drawPot(canvas: Canvas, cx: Float, cy: Float, base: Float, intensity: Float) {
        val potW = base * 0.48f; val potH = base * 0.28f
        paint.style = Paint.Style.FILL
        paint.color = Color.argb((120 * intensity).toInt().coerceIn(50, 220), 235, 245, 255)
        for (i in 0..2) {
            val t = ((phase / (Math.PI * 2).toFloat()) + i * 0.33f) % 1f
            canvas.drawCircle(cx + (i - 1) * potW * 0.24f + sin(phase + i).toFloat() * 8f * intensity, cy - potH * 0.55f - t * base * 0.32f, base * (0.045f + 0.03f * t), paint)
        }
        paint.color = Color.rgb(65, 75, 92)
        rect.set(cx - potW / 2f, cy - potH / 2f, cx + potW / 2f, cy + potH / 2f)
        canvas.drawRoundRect(rect, 18f, 18f, paint)
        val jump = abs(sin(phase * (1.5f + intensity))).toFloat() * base * 0.09f * intensity
        canvas.save(); canvas.translate(cx, cy - potH / 2f - jump); canvas.rotate(sin(phase * 3f).toFloat() * 6f * intensity)
        paint.color = Color.rgb(185, 198, 214)
        rect.set(-potW * 0.54f, -12f, potW * 0.54f, 6f)
        canvas.drawRoundRect(rect, 10f, 10f, paint); canvas.restore()
        textPaint.textSize = base * 0.26f
        canvas.drawText(emoji, cx + potW * 0.42f, cy - potH * 0.3f, textPaint)
    }

    private fun drawAlert(canvas: Canvas, cx: Float, cy: Float, base: Float, intensity: Float) {
        paint.style = Paint.Style.FILL
        paint.color = Color.argb((75 + 90 * abs(sin(phase * 2f))).toInt(), 255, 65, 54)
        canvas.drawCircle(cx, cy - base * 0.05f, base * 0.34f * (0.85f + 0.15f * sin(phase * 3f).toFloat() * intensity), paint)
        drawEmoji(canvas, cx, cy, base, intensity)
    }

    private fun drawBounce(canvas: Canvas, cx: Float, cy: Float, base: Float, intensity: Float) {
        val jump = abs(sin(phase * 2f)).toFloat() * base * 0.12f * intensity
        canvas.save(); canvas.translate(cx, cy - jump); canvas.rotate(sin(phase * 2f).toFloat() * 10f * intensity)
        textPaint.textSize = base * 0.48f; canvas.drawText(emoji, 0f, base * 0.14f, textPaint); canvas.restore()
    }

    private fun drawEmoji(canvas: Canvas, cx: Float, cy: Float, base: Float, intensity: Float) {
        val scale = 1f + 0.08f * sin(phase * 2f).toFloat() * intensity
        canvas.save(); canvas.translate(cx, cy + sin(phase).toFloat() * 10f * intensity); canvas.scale(scale, scale)
        textPaint.textSize = base * 0.46f; canvas.drawText(emoji, 0f, base * 0.14f, textPaint); canvas.restore()
    }
}