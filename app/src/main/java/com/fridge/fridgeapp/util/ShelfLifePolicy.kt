package com.fridge.fridgeapp.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object ShelfLifePolicy {
    fun defaultDays(category: String): Int = when (category.trim()) {
        "蔬菜" -> 5
        "水果" -> 7
        "肉类" -> 3
        "海鲜" -> 2
        "蛋奶" -> 7
        "主食" -> 30
        "调味品" -> 180
        else -> 7
    }

    fun expiryDate(category: String, today: Calendar = Calendar.getInstance()): String {
        val date = (today.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, defaultDays(category))
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(date.time)
    }

    fun categoryForIngredient(name: String): String {
        val normalized = name.trim().lowercase()
        val rules = listOf(
            "蛋奶" to listOf("鸡蛋", "鸭蛋", "牛奶", "酸奶", "奶酪", "蛋", "奶"),
            "肉类" to listOf("猪肉", "牛肉", "羊肉", "鸡肉", "火腿", "培根", "肉"),
            "海鲜" to listOf("虾", "鱼", "蟹", "贝", "海鲜"),
            "水果" to listOf("苹果", "香蕉", "橙", "梨", "葡萄", "水果"),
            "主食" to listOf("米", "面", "馒头", "面包", "燕麦", "粉"),
            "调味品" to listOf("盐", "糖", "醋", "酱油", "油", "酱", "蜂蜜"),
            "蔬菜" to listOf(
                "番茄", "西红柿", "土豆", "马铃薯", "青椒", "白菜", "青菜",
                "菠菜", "葱", "蒜", "胡萝卜", "黄瓜", "菜"
            )
        )
        return rules.firstOrNull { (_, aliases) ->
            aliases.any { alias ->
                if (alias.length == 1) normalized == alias else normalized.contains(alias)
            }
        }?.first ?: "其他"
    }
}
