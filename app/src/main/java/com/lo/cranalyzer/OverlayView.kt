package com.lo.cranalyzer

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator

data class ThreatBox(val rect: RectF, val color: Int)

class OverlayView(context: Context) : View(context) {

    var threats: List<ThreatBox> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    private var pulse = 0f
    private val pulseAnim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1200
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            pulse = it.animatedValue as Float
            invalidate()
        }
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeJoin = Paint.Join.ROUND
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        pulseAnim.start()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (t in threats) {
            val grow = 6f * pulse
            val r = RectF(t.rect).apply { inset(-grow, -grow) }
            paint.color = t.color
            paint.alpha = (140 + 115 * (1f - pulse)).toInt()
            paint.setShadowLayer(12f, 0f, 0f, t.color)
            canvas.drawRoundRect(r, 16f, 16f, paint)
        }
    }

    override fun onDetachedFromWindow() {
        pulseAnim.cancel()
        super.onDetachedFromWindow()
    }
}
