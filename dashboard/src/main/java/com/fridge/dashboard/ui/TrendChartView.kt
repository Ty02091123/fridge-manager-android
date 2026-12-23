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
import com.fridge.dashboard.data.DailyActivity
import kotlin.math.max

class TrendChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val density = resources.displayMetrics.density
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(10f)
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.on_surface_variant)
    }
    private val legendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(11f)
        color = ContextCompat.getColor(context, R.color.on_surface_variant)
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var data: List<DailyActivity> = emptyList()

    fun setData(items: List<DailyActivity>) {
        data = items
        contentDescription = data.joinToString("，") {
            "${it.label} 入库${it.stockIn} 消耗${it.consumed} 浪费${it.waste}"
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val paddingTop = 34 * density
        val bottom = height - 24 * density
        val chartHeight = (bottom - paddingTop).coerceAtLeast(1f)
        val maxValue = max(1, data.maxOfOrNull { max(it.stockIn, max(it.consumed, it.waste)) } ?: 1)

        val legend = listOf(
            Triple(R.string.legend_stock_in, R.color.chart_primary, "入库"),
            Triple(R.string.legend_consumed, R.color.chart_consumed, "消耗"),
            Triple(R.string.legend_waste, R.color.status_expired, "浪费")
        )
        var legendX = 4 * density
        legend.forEach { (_, color, label) ->
            barPaint.color = ContextCompat.getColor(context, color)
            canvas.drawCircle(legendX + 5 * density, 13 * density, 4 * density, barPaint)
            canvas.drawText(label, legendX + 14 * density, 17 * density, legendPaint)
            legendX += 64 * density
        }

        if (data.isEmpty()) return
        val slotWidth = width.toFloat() / data.size
        val barWidth = (slotWidth * 0.19f).coerceAtMost(12 * density)
        data.forEachIndexed { index, day ->
            val centerX = slotWidth * index + slotWidth / 2
            drawBar(
                canvas,
                centerX - barWidth * 1.25f,
                day.stockIn,
                maxValue,
                bottom,
                chartHeight,
                barWidth,
                R.color.chart_primary
            )
            drawBar(
                canvas,
                centerX,
                day.consumed,
                maxValue,
                bottom,
                chartHeight,
                barWidth,
                R.color.chart_consumed
            )
            drawBar(
                canvas,
                centerX + barWidth * 1.25f,
                day.waste,
                maxValue,
                bottom,
                chartHeight,
                barWidth,
                R.color.status_expired
            )
            canvas.drawText(day.label, centerX, height - 5 * density, labelPaint)
        }
    }

    private fun drawBar(
        canvas: Canvas,
        centerX: Float,
        value: Int,
        maxValue: Int,
        bottom: Float,
        chartHeight: Float,
        barWidth: Float,
        color: Int
    ) {
        val barHeight = chartHeight * value / maxValue
        barPaint.color = ContextCompat.getColor(context, color)
        canvas.drawRoundRect(
            RectF(centerX - barWidth / 2, bottom - barHeight, centerX + barWidth / 2, bottom),
            barWidth / 2,
            barWidth / 2,
            barPaint
        )
    }

    private fun sp(value: Float) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        value,
        resources.displayMetrics
    )
}
