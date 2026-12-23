package com.fridge.dashboard.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

object DashboardAiClient {
    private const val ENDPOINT = "https://api.deepseek.com/chat/completions"

    suspend fun generateWeeklyReport(
        apiKey: String,
        analytics: DashboardAnalytics
    ): String = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) { "请先配置 DeepSeek API Key" }
        val categoryJson = JSONArray(analytics.categoryInventory.map {
            JSONObject().put("分类", it.category).put("件数", it.amount)
        })
        val wasteJson = JSONArray(analytics.wasteCategories.map {
            JSONObject().put("分类", it.category).put("浪费件数", it.amount)
        })
        val fact = JSONObject()
            .put("统计周期天数", analytics.periodDays)
            .put("健康分", analytics.healthScore)
            .put("健康等级", analytics.healthLevel)
            .put("当前食材种数", analytics.totalSpecies)
            .put("临期种数", analytics.expiringCount)
            .put("过期种数", analytics.expiredCount)
            .put("周期入库件数", analytics.stockIn)
            .put("周期消耗件数", analytics.consumed)
            .put("周期浪费件数", analytics.waste)
            .put("浪费率", "${(analytics.wasteRate * 100).roundToInt()}%")
            .put("烹饪记录次数", analytics.recipeCookCount)
            .put("最常做菜谱", analytics.mostCookedRecipe)
            .put("分类库存", categoryJson)
            .put("浪费分类", wasteJson)
            .put("购物清单完成", "${analytics.shoppingPurchased}/${analytics.shoppingTotal}")

        val requestBody = JSONObject().apply {
            put("model", "deepseek-chat")
            put("temperature", 0.3)
            put("stream", false)
            put(
                "messages",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("role", "system")
                            .put("content", "你是冰箱数据看板的分析师。根据给定真实统计写一份中文周报，包含总体评价、主要问题、下周三个具体行动。不要编造未提供的数据，控制在 350 字内。")
                    )
                    .put(
                        JSONObject()
                            .put("role", "user")
                            .put("content", "以下是本地计算的统计事实：${fact}")
                    )
            )
        }.toString()

        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }
        try {
            connection.outputStream.use { it.write(requestBody.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.use {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText()
            }.orEmpty()
            if (status !in 200..299) {
                error(
                    when (status) {
                        401 -> "API Key 无效"
                        402 -> "DeepSeek 余额不足"
                        429 -> "请求过于频繁，请稍后再试"
                        else -> "DeepSeek 请求失败（HTTP $status）"
                    }
                )
            }
            JSONObject(response)
                .optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                ?.takeIf(String::isNotBlank)
                ?: error("AI 未返回有效周报")
        } finally {
            connection.disconnect()
        }
    }
}
