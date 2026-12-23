package com.fridge.dashboard.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.content.ContextCompat
import com.fridge.dashboard.R
import kotlin.math.min

class HealthScoreView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val density = resources.displayMetrics.density
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 16 * density
        strokeCap = Paint.Cap.ROUND
    }
    private val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = sp(34f)
        isFakeBoldText = true
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = sp(12f)
    }
    private val bounds = RectF()
    private var score = 0
    private var level = "数据不足"

    fun setData(value: Int, text: String) {
        score = value.coerceIn(0, 100)
        level = text
        contentDescription = "冰箱健康分 $score，$level"
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = min(width, height) / 2f - ringPaint.strokeWidth
        bounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
        ringPaint.color = ContextCompat.getColor(context, R.color.chart_track)
        canvas.drawArc(bounds, 0f, 360f, false, ringPaint)
        val color = when {
            score >= 85 -> R.color.status_fresh
            score >= 70 -> R.color.health_good
            score >= 55 -> R.color.status_expiring
            else -> R.color.status_expired
        }
        ringPaint.color = ContextCompat.getColor(context, color)
        canvas.drawArc(bounds, -90f, 360f * score / 100f, false, ringPaint)
        scorePaint.color = ContextCompat.getColor(context, R.color.on_surface)
        canvas.drawText(score.toString(), cx, cy + scorePaint.textSize / 3f, scorePaint)
        labelPaint.color = ContextCompat.getColor(context, R.color.on_surface_variant)
        canvas.drawText(level, cx, cy + scorePaint.textSize * 0.85f, labelPaint)
    }

    private fun sp(value: Float) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        value,
        resources.displayMetrics
    )
}
