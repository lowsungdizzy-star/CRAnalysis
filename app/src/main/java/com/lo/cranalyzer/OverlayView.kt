package com.lo.cranalyzer

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator

class OverlayView(context: Context) : View(context) {

    var threats: List<DetectedThreat> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    var advice: Advice? = null
        set(value) {
            if (value != field) {
                field = value
                arrowProgress = 0f
                arrowAnim.start()
            }
            invalidate()
        }

    var status: String = ""
        set(value) {
            if (value != field) {
                field = value
                invalidate()
            }
        }

    private var pulse = 0f
    private var arrowProgress = 0f

    private val pulseAnim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1200
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            pulse = it.animatedValue as Float
            invalidate()
        }
    }

    private val arrowAnim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 280
        interpolator = PathInterpolator(0.2f, 0.8f, 0.2f, 1f)
        addUpdateListener {
            arrowProgress = it.animatedValue as Float
            invalidate()
        }
    }

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeJoin = Paint.Join.ROUND
    }

    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
    }

    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xCC000000.toInt()
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 34f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val statusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFEB3B.toInt()
        textSize = 30f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setShadowLayer(8f, 0f, 0f, 0xCC000000.toInt())
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        pulseAnim.start()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        // 0. Диагностика
        if (status.isNotEmpty()) {
            canvas.drawText(status, 30f, 48f, statusPaint)
        }

        // 1. Контуры угроз
        for (t in threats) {
            val grow = 5f * pulse
            val r = RectF(
                t.rect.left * w - grow,
                t.rect.top * h - grow,
                t.rect.right * w + grow,
                t.rect.bottom * h + grow
            )
            outlinePaint.color = t.color
            outlinePaint.alpha = (150 + 105 * (1f - pulse)).toInt()
            outlinePaint.setShadowLayer(14f, 0f, 0f, t.color)
            canvas.drawRoundRect(r, 18f, 18f, outlinePaint)
        }

        // 2. Стрелка + панель
        val a = advice
        if (a != null) {
            val from = PointF(w * 0.5f, h * 0.90f)
            val to = PointF(a.placement.x * w, a.placement.y * h)
            val ctrl = PointF(
                (from.x + to.x) / 2f + (to.x - from.x) * 0.15f,
                (from.y + to.y) / 2f
            )
            val path = Path().apply {
                moveTo(from.x, from.y)
                quadTo(ctrl.x, ctrl.y, to.x, to.y)
            }
            val measure = PathMeasure(path, false)
            val len = measure.length
            val partial = Path()
            measure.getSegment(0f, len * arrowProgress, partial, true)

            arrowPaint.color = a.color
            arrowPaint.setShadowLayer(16f, 0f, 0f, a.color)
            canvas.drawPath(partial, arrowPaint)

            if (arrowProgress > 0.15f) {
                val pos = FloatArray(2)
                val tan = FloatArray(2)
                measure.getPosTan(len * arrowProgress, pos, tan)
                val angle = Math.atan2(tan[1].toDouble(), tan[0].toDouble())
                val headLen = 34f
                val p1 = PointF(
                    (pos[0] - headLen * Math.cos(angle) + headLen * 0.6 * Math.sin(angle)).toFloat(),
                    (pos[1] - headLen * Math.sin(angle) - headLen * 0.6 * Math.cos(angle)).toFloat()
                )
                val p2 = PointF(
                    (pos[0] - headLen * Math.cos(angle) - headLen * 0.6 * Math.sin(angle)).toFloat(),
                    (pos[1] - headLen * Math.sin(angle) + headLen * 0.6 * Math.cos(angle)).toFloat()
                )
                val head = Path().apply {
                    moveTo(pos[0], pos[1])
                    lineTo(p1.x, p1.y)
                    lineTo(p2.x, p2.y)
                    close()
                }
                headPaint.color = a.color
                headPaint.setShadowLayer(16f, 0f, 0f, a.color)
                canvas.drawPath(head, headPaint)
            }

            val pad = 28f
            val textW = textPaint.measureText(a.text)
            val panelRect = RectF(
                w * 0.5f - textW / 2f - pad,
                60f,
                w * 0.5f + textW / 2f + pad,
                130f
            )
            canvas.drawRoundRect(panelRect, 24f, 24f, panelPaint)
            canvas.drawText(a.text, w * 0.5f - textW / 2f, 106f, textPaint)
        }
    }

    override fun onDetachedFromWindow() {
        pulseAnim.cancel()
        arrowAnim.cancel()
        super.onDetachedFromWindow()
    }
}
