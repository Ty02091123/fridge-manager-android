package com.fridge.dashboard.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

data class CategoryAmount(
    val category: String,
    val amount: Int
)

data class DailyActivity(
    val dayStart: Long,
    val label: String,
    val stockIn: Int,
    val consumed: Int,
    val waste: Int
)

data class DashboardAnalytics(
    val periodDays: Int,
    val totalSpecies: Int,
    val totalUnits: Int,
    val freshCount: Int,
    val expiringCount: Int,
    val expiredCount: Int,
    val stockIn: Int,
    val consumed: Int,
    val waste: Int,
    val wasteRate: Double,
    val healthScore: Int,
    val healthLevel: String,
    val categoryInventory: List<CategoryAmount>,
    val wasteCategories: List<CategoryAmount>,
    val topWastedFood: String,
    val topWasteCategory: String,
    val mostCookedRecipe: String,
    val recipeCookCount: Int,
    val expiringNames: List<String>,
    val shoppingTotal: Int,
    val shoppingPurchased: Int,
    val shoppingPending: Int,
    val trend: List<DailyActivity>,
    val insights: List<String>
)

object AnalyticsCalculator {
    private val labelFormat = SimpleDateFormat("M/d", Locale.CHINA)

    fun calculate(
        foods: List<FoodItem>,
        events: List<EventItem>,
        shopping: List<ShoppingItem>,
        periodDays: Int = 7,
        nowMillis: Long = System.currentTimeMillis()
    ): DashboardAnalytics {
        val safePeriod = periodDays.coerceIn(1, 365)
        val todayStart = startOfDay(nowMillis)
        val periodStart = dayStartOffset(todayStart, -(safePeriod - 1))
        val periodEvents = events.filter { it.occurredAt >= periodStart && it.occurredAt <= nowMillis }

        fun typeIn(type: String) = periodEvents.filter { it.type == type }
        fun sum(types: Set<String>) = periodEvents
            .filter { it.type in types }
            .sumOf { it.quantity }

        val stockIn = sum(setOf("STOCK_IN"))
        val consumed = sum(setOf("COOK_CONSUMED", "MANUAL_CONSUMED"))
        val waste = sum(setOf("DISCARDED_EXPIRED", "DISCARDED_MANUAL"))
        val wasteRate = if (consumed + waste == 0) 0.0
        else waste.toDouble() / (consumed + waste)

        val expiringFoods = foods.filter { food ->
            val days = DashboardDateUtils.daysUntil(food.expireDate)
            days != null && days in 0..7
        }
        val expiredFoods = foods.filter { DashboardDateUtils.isExpired(it.expireDate) }
        val freshCount = (foods.size - expiringFoods.size - expiredFoods.size).coerceAtLeast(0)
        val totalUnits = foods.sumOf { it.count }

        val categoryInventory = foods
            .groupBy { it.type.ifBlank { "其他" } }
            .map { (category, items) -> CategoryAmount(category, items.sumOf { it.count }) }
            .sortedByDescending { it.amount }

        val wasteEvents = periodEvents.filter {
            it.type == "DISCARDED_EXPIRED" || it.type == "DISCARDED_MANUAL"
        }
        val wasteCategories = wasteEvents
            .groupBy { it.category.ifBlank { "其他" } }
            .map { (category, items) -> CategoryAmount(category, items.sumOf { it.quantity }) }
            .sortedByDescending { it.amount }
        val topWastedFood = wasteEvents
            .groupBy { it.foodName }
            .mapValues { (_, items) -> items.sumOf { it.quantity } }
            .maxByOrNull { it.value }
            ?.let { "${it.key}（${it.value} 件）" }
            .orEmpty()

        val cookSessions = periodEvents
            .filter { it.type == "COOK_CONSUMED" }
            .distinctBy { Triple(it.note, it.occurredAt / 60_000, it.source) }
        val recipeNames = cookSessions.mapNotNull { event ->
            event.note
                .removePrefix("菜谱：")
                .takeUnless { it.isBlank() || it == event.note }
        }
        val mostCooked = recipeNames.groupingBy { it }.eachCount().maxByOrNull { it.value }
        val recipeCookCount = cookSessions.count { it.note.startsWith("菜谱：") || it.note == "AI 组合菜谱" }

        val expiredUnits = expiredFoods.sumOf { it.count }
        val expiryScore = if (totalUnits == 0) 30.0 else {
            35.0 * (1.0 - expiredUnits.toDouble() / totalUnits).coerceIn(0.0, 1.0)
        }
        val wasteScore = 30.0 * (1.0 - wasteRate).coerceIn(0.0, 1.0)
        val flow = stockIn + consumed + waste
        val turnoverScore = if (flow == 0) 10.0 else {
            20.0 * (consumed.toDouble() / flow).coerceIn(0.0, 1.0)
        }
        val cookingScore = 15.0 * (recipeCookCount.toDouble() / 5.0).coerceIn(0.0, 1.0)
        val healthScore = (expiryScore + wasteScore + turnoverScore + cookingScore)
            .roundToInt()
            .coerceIn(0, 100)
        val healthLevel = when {
            healthScore >= 85 -> "优秀"
            healthScore >= 70 -> "良好"
            healthScore >= 55 -> "需要关注"
            else -> "建议改善"
        }

        val trend = buildTrend(todayStart, events)
        val shoppingPurchased = shopping.count { it.purchased }
        val shoppingPending = shopping.size - shoppingPurchased
        val expiringNames = expiringFoods.map { it.name }.distinct().take(6)

        val insights = buildList {
            if (expiredFoods.isNotEmpty()) {
                add("当前有 ${expiredFoods.size} 种食材已经过期，共 $expiredUnits 件，请及时清理并记录。")
            }
            if (expiringFoods.isNotEmpty()) {
                add("7 天内临期：${expiringNames.joinToString("、")}，可交给 AI 冰箱主厨安排优先消耗。")
            }
            if (waste > 0) {
                val category = wasteCategories.firstOrNull()?.let { "${it.category} ${it.amount} 件" }
                    ?: "暂无分类"
                add("近 $safePeriod 天浪费 $waste 件，浪费率 ${(wasteRate * 100).roundToInt()}%，主要是$category。")
                if (topWastedFood.isNotBlank()) {
                    add("最常被丢弃的是 $topWastedFood，建议减少单次购买数量并提前安排菜谱。")
                }
            }
            if (recipeCookCount > 0) {
                val favorite = mostCooked?.let { "，最常制作“${it.key}”" }.orEmpty()
                add("近 $safePeriod 天记录了 $recipeCookCount 次烹饪$favorite。")
            }
            if (shopping.isNotEmpty()) {
                add("购物清单共 ${shopping.size} 项，已购买入库 $shoppingPurchased 项，仍有 $shoppingPending 项待购买。")
            }
            if (isEmpty()) {
                add(
                    if (foods.isEmpty()) "主 App 中还没有库存，完成入库和消耗后这里会生成分析。"
                    else "继续记录入库、烹饪和丢弃操作，系统会逐步给出更准确的趋势洞察。"
                )
            }
        }.take(5)

        return DashboardAnalytics(
            periodDays = safePeriod,
            totalSpecies = foods.size,
            totalUnits = totalUnits,
            freshCount = freshCount,
            expiringCount = expiringFoods.size,
            expiredCount = expiredFoods.size,
            stockIn = stockIn,
            consumed = consumed,
            waste = waste,
            wasteRate = wasteRate,
            healthScore = healthScore,
            healthLevel = healthLevel,
            categoryInventory = categoryInventory,
            wasteCategories = wasteCategories,
            topWastedFood = topWastedFood,
            topWasteCategory = wasteCategories.firstOrNull()?.category.orEmpty(),
            mostCookedRecipe = mostCooked?.key.orEmpty(),
            recipeCookCount = recipeCookCount,
            expiringNames = expiringNames,
            shoppingTotal = shopping.size,
            shoppingPurchased = shoppingPurchased,
            shoppingPending = shoppingPending,
            trend = trend,
            insights = insights
        )
    }

    private fun buildTrend(todayStart: Long, events: List<EventItem>): List<DailyActivity> {
        return (6 downTo 0).map { offset ->
            val start = dayStartOffset(todayStart, -offset)
            val end = dayStartOffset(start, 1)
            val dayEvents = events.filter { it.occurredAt in start until end }
            DailyActivity(
                dayStart = start,
                label = synchronized(labelFormat) { labelFormat.format(start) },
                stockIn = dayEvents.filter { it.type == "STOCK_IN" }.sumOf { it.quantity },
                consumed = dayEvents.filter {
                    it.type == "MANUAL_CONSUMED" || it.type == "COOK_CONSUMED"
                }.sumOf { it.quantity },
                waste = dayEvents.filter {
                    it.type == "DISCARDED_EXPIRED" || it.type == "DISCARDED_MANUAL"
                }.sumOf { it.quantity }
            )
        }
    }

    private fun startOfDay(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun dayStartOffset(start: Long, offsetDays: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = start
            add(Calendar.DAY_OF_YEAR, offsetDays)
        }.timeInMillis
}
