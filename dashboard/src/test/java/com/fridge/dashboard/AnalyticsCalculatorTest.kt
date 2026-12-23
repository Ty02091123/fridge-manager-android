package com.fridge.dashboard

import com.fridge.dashboard.data.AnalyticsCalculator
import com.fridge.dashboard.data.EventItem
import com.fridge.dashboard.data.FoodItem
import com.fridge.dashboard.data.ShoppingItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class AnalyticsCalculatorTest {
    @Test
    fun calculatesWasteConsumptionAndSevenDayTrend() {
        val now = System.currentTimeMillis()
        val foods = listOf(
            FoodItem(1, "番茄", "蔬菜", 2, dateAfterDays(1)),
            FoodItem(2, "牛奶", "蛋奶", 1, dateAfterDays(-1)),
            FoodItem(3, "土豆", "蔬菜", 4, dateAfterDays(20))
        )
        val events = listOf(
            event("番茄", "蔬菜", "STOCK_IN", 3, now - 2 * 86_400_000L),
            event("番茄", "蔬菜", "COOK_CONSUMED", 1, now - 86_400_000L),
            event("牛奶", "蛋奶", "DISCARDED_EXPIRED", 1, now - 3_600_000L),
            event("鸡蛋", "蛋奶", "COOK_CONSUMED", 2, now - 120_000L, "菜谱：鸡蛋羹")
        )
        val shopping = listOf(
            ShoppingItem(1, "青椒", "蔬菜", 2, "菜谱", true, now),
            ShoppingItem(2, "鸡蛋", "蛋奶", 3, "菜谱", false, null)
        )

        val result = AnalyticsCalculator.calculate(foods, events, shopping, 7, now)

        assertEquals(3, result.totalSpecies)
        assertEquals(1, result.expiringCount)
        assertEquals(1, result.expiredCount)
        assertEquals(3, result.stockIn)
        assertEquals(3, result.consumed)
        assertEquals(1, result.waste)
        assertEquals(7, result.trend.size)
        assertEquals("蛋奶", result.topWasteCategory)
        assertEquals(1, result.shoppingPurchased)
        assertEquals(1, result.shoppingPending)
        assertTrue(result.healthScore in 0..100)
        assertTrue(result.insights.isNotEmpty())
    }

    private fun event(
        name: String,
        category: String,
        type: String,
        quantity: Int,
        at: Long,
        note: String = ""
    ) = EventItem(1, name, category, type, quantity, at, "测试", note)

    private fun dateAfterDays(days: Int): String {
        val calendar = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, days) }
        return SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(calendar.time)
    }
}
