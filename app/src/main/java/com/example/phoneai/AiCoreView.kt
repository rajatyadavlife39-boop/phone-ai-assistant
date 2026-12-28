package com.example.phoneai

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

class AiCoreView(context: Context) : View(context) {
    enum class State { IDLE, LISTENING, THINKING, SPEAKING, EXECUTING, ERROR }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var state = State.IDLE
    private var amplitude = 0f
    private var active = true
    private val particles = List(28) { index -> (index * 0.6180339f) % 1f }

    fun setState(value: State) {
        state = value
        invalidate()
    }

    fun setAmplitude(value: Float) {
        amplitude = value.coerceIn(0f, 1f)
        if (state == State.LISTENING) invalidate()
    }

    fun setActive(value: Boolean) {
        active = value
        if (value) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        val cx = width / 2f
        val cy = height / 2f
        val base = (width.coerceAtMost(height) * 0.29f).coerceAtLeast(1f)
        val pulse = when (state) {
            State.LISTENING -> amplitude * 16f
            State.THINKING -> 5f + 4f * sin(now / 170.0).toFloat().let { (it + 1f) / 2f }
            State.SPEAKING -> 4f + 8f * sin(now / 95.0).toFloat().let { (it + 1f) / 2f }
            State.EXECUTING -> 7f + 6f * sin(now / 120.0).toFloat().let { (it + 1f) / 2f }
            State.ERROR -> 2f + 4f * sin(now / 100.0).toFloat().let { (it + 1f) / 2f }
            State.IDLE -> 3f * sin(now / 850.0).toFloat().let { (it + 1f) / 2f }
        }
        val (core, glow) = when (state) {
            State.ERROR -> Color.rgb(255, 75, 110) to Color.rgb(130, 20, 70)
            State.THINKING -> Color.rgb(153, 94, 255) to Color.rgb(38, 84, 255)
            State.SPEAKING -> Color.rgb(40, 240, 240) to Color.rgb(55, 87, 255)
            State.EXECUTING -> Color.rgb(60, 220, 255) to Color.rgb(125, 45, 255)
            State.LISTENING -> Color.rgb(52, 200, 255) to Color.rgb(38, 87, 255)
            State.IDLE -> Color.rgb(93, 133, 255) to Color.rgb(130, 54, 255)
        }

        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(cx, cy, base * 2.2f,
            intArrayOf(Color.argb(0, Color.red(glow), Color.green(glow), Color.blue(glow)),
                Color.argb(34, Color.red(glow), Color.green(glow), Color.blue(glow)),
                Color.TRANSPARENT),
            floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, base * 2.2f, paint)
        paint.shader = null

        paint.style = Paint.Style.STROKE
        for (ring in 0..2) {
            paint.color = Color.argb(72 - ring * 13, Color.red(core), Color.green(core), Color.blue(core))
            paint.strokeWidth = if (ring == 1) 1.8f else 1.1f
            val rotation = now / (if (state == State.THINKING || state == State.EXECUTING) 18f else 42f) *
                (if (ring % 2 == 0) 1f else -1f)
            canvas.save()
            canvas.rotate(rotation, cx, cy)
            canvas.drawCircle(cx, cy, base * (1.04f + ring * 0.2f) + pulse * (ring + 1) / 3f, paint)
            if (ring == 1) {
                canvas.drawOval(cx - base * 1.48f, cy - base * 0.28f, cx + base * 1.48f,
                    cy + base * 0.28f, paint)
            }
            canvas.restore()
        }

        paint.style = Paint.Style.FILL
        for ((index, position) in particles.withIndex()) {
            val angle = position * (Math.PI * 2) +
                now / (if (state == State.THINKING || state == State.EXECUTING) 520.0 else 1500.0)
            val radius = base * (1.12f + (index % 4) * 0.15f)
            val x = cx + cos(angle).toFloat() * radius
            val y = cy + sin(angle).toFloat() * radius
            paint.color = Color.argb(90 + index % 120, Color.red(core), Color.green(core), Color.blue(core))
            canvas.drawCircle(x, y, if (index % 5 == 0) 2.4f else 1.2f, paint)
        }

        paint.shader = RadialGradient(cx - base * 0.28f, cy - base * 0.34f, base * 1.4f,
            intArrayOf(Color.rgb(185, 218, 255), core, glow, Color.rgb(5, 10, 30)),
            floatArrayOf(0f, 0.25f, 0.64f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, base * 0.82f + pulse * 0.28f, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.color = Color.argb(200, 180, 214, 255)
        paint.strokeWidth = 1.4f
        canvas.drawCircle(cx, cy, base * 0.82f + pulse * 0.28f, paint)
        paint.style = Paint.Style.FILL

        if (active && isAttachedToWindow) postInvalidateOnAnimation()
    }
}
