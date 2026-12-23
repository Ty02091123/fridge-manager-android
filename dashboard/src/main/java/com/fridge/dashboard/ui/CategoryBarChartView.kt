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
import com.fridge.dashboard.data.CategoryAmount
import kotlin.math.max

class CategoryBarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val density = resources.displayMetrics.density
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(13f)
        color = ContextCompat.getColor(context, R.color.on_surface)
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(12f)
        textAlign = Paint.Align.RIGHT
        color = ContextCompat.getColor(context, R.color.on_surface_variant)
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.chart_primary)
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.chart_track)
    }
    private var data: List<CategoryAmount> = emptyList()

    fun setData(items: List<CategoryAmount>) {
        data = items.take(6)
        contentDescription = data.joinToString("，") { "${it.category} ${it.amount} 件" }
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredHeight = (data.size.coerceAtLeast(1) * 42 * density + 12 * density).toInt()
        setMeasuredDimension(
            resolveSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (data.isEmpty()) {
            canvas.drawText("暂无分类库存", 12 * density, 28 * density, labelPaint)
            return
        }
        val maxValue = max(1, data.maxOf { it.amount })
        val rowHeight = height.toFloat() / data.size
        data.forEachIndexed { index, item ->
            val top = index * rowHeight
            val textY = top + rowHeight * 0.42f
            canvas.drawText(item.category.take(5), 4 * density, textY, labelPaint)
            canvas.drawText(item.amount.toString(), width - 4 * density, textY, valuePaint)
            val left = 72 * density
            val right = width - 42 * density
            val barTop = top + rowHeight * 0.55f
            val barBottom = top + rowHeight * 0.82f
            canvas.drawRoundRect(
                RectF(left, barTop, right, barBottom),
                barBottom - barTop,
                barBottom - barTop,
                trackPaint
            )
            val fraction = item.amount.toFloat() / maxValue
            canvas.drawRoundRect(
                RectF(left, barTop, left + (right - left) * fraction, barBottom),
                barBottom - barTop,
                barBottom - barTop,
                barPaint
            )
        }
    }

    private fun sp(value: Float) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        value,
        resources.displayMetrics
    )
}
