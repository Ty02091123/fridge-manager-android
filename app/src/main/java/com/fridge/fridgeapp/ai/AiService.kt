package com.fridge.fridgeapp.ai

import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.recipe.Recipe
import com.fridge.fridgeapp.util.ExpiryUtils
import com.fridge.fridgeapp.util.ShelfLifePolicy
import org.json.JSONObject

class AiService(
    private val client: DeepSeekClient = DeepSeekClient()
) {
    suspend fun planMeals(
        apiKey: String,
        request: String,
        foods: List<Food>,
        recipes: List<Recipe>
    ): AiMealPlan {
        val inventoryJson = foods.take(80).joinToString(",", "[", "]") { food ->
            JSONObject()
                .put("name", food.name)
                .put("category", food.type)
                .put("count", food.count)
                .put("daysLeft", ExpiryUtils.daysUntilExpiry(food.expireDate) ?: -999)
                .toString()
        }
        val candidateJson = recipes.joinToString(",", "[", "]") { recipe ->
            JSONObject()
                .put("id", recipe.id)
                .put("name", recipe.name)
                .put("baseServings", recipe.baseServings)
                .put(
                    "ingredients",
                    recipe.requiredIngredients.joinToString("、") {
                        "${it.name}×${it.amount}"
                    }
                )
                .toString()
        }
        val content = client.chatJson(
            apiKey = apiKey,
            systemPrompt = """
                你是冰箱管家的膳食规划助手。只能从 candidates 中选择菜谱 id。
                不要把过期食材视为可用；优先消耗 daysLeft 较小但大于等于 0 的食材。
                只输出 JSON：{"summary":"总体理由","meals":[{"recipeId":1,"servings":2,"reason":"推荐理由"}],"notes":"提醒"}。
            """.trimIndent(),
            userPrompt = "用户需求：$request\n库存：$inventoryJson\n候选菜谱：$candidateJson"
        )
        val json = JSONObject(content)
        val validIds = recipes.map { it.id }.toSet()
        val mealsJson = json.optJSONArray("meals")
            ?: throw AiServiceException("AI 未返回膳食方案")
        val meals = buildList {
            for (index in 0 until mealsJson.length()) {
                val item = mealsJson.optJSONObject(index) ?: continue
                val id = item.optInt("recipeId", 0)
                if (id !in validIds) continue
                add(
                    AiMealSelection(
                        recipeId = id,
                        servings = item.optInt("servings", 2).coerceIn(1, 20),
                        reason = item.optString("reason").take(240)
                    )
                )
            }
        }
        if (meals.isEmpty()) throw AiServiceException("AI 返回的菜谱不存在，请重新生成")
        return AiMealPlan(
            summary = json.optString("summary").take(500),
            meals = meals.take(4),
            notes = json.optString("notes").take(500)
        )
    }

    suspend fun generateRecipe(apiKey: String, request: String): AiRecipeDraft {
        val content = client.chatJson(
            apiKey = apiKey,
            systemPrompt = """
                你是家常菜谱设计助手。只输出 JSON：
                {"name":"菜名","baseServings":2,"requiredIngredients":["食材名:数量"],"optionalIngredients":["食材名:数量"],"steps":"1. 步骤一\n2. 步骤二"}。
                食材使用常见中文名称；数量必须是正整数；不要输出多余字段。
            """.trimIndent(),
            userPrompt = request
        )
        val json = JSONObject(content)
        val name = json.optString("name").trim().take(30)
        val steps = json.optString("steps").trim().take(3000)
        val required = json.optJSONArray("requiredIngredients")
            ?.let { array ->
                (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
            }.orEmpty()
        if (name.isBlank() || steps.isBlank() || required.isEmpty()) {
            throw AiServiceException("AI 返回的菜谱内容不完整，请重试")
        }
        val optional = json.optJSONArray("optionalIngredients")
            ?.let { array ->
                (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
            }.orEmpty()
        return AiRecipeDraft(
            name = name,
            requiredIngredients = required.take(20),
            optionalIngredients = optional.take(12),
            steps = steps,
            baseServings = json.optInt("baseServings", 2).coerceIn(1, 12)
        )
    }

    suspend fun parseReceipt(apiKey: String, ocrText: String): List<AiReceiptItem> {
        val content = client.chatJson(
            apiKey = apiKey,
            systemPrompt = """
                你负责把购物小票 OCR 文本整理成食材。忽略价格、门店、电话和合计。
                只输出 JSON：{"items":[{"name":"番茄","category":"蔬菜","quantity":3}]}。
                category 只能是 蔬菜、水果、肉类、海鲜、蛋奶、主食、调味品、其他。
            """.trimIndent(),
            userPrompt = ocrText.take(6000)
        )
        val items = JSONObject(content).optJSONArray("items")
            ?: throw AiServiceException("AI 未识别出采购清单")
        val parsed = buildList {
            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue
                val name = item.optString("name").trim()
                val quantity = item.optInt("quantity", 1).coerceIn(1, 999)
                if (name.isNotBlank()) {
                    val category = item.optString("category")
                        .takeIf { it in VALID_CATEGORIES }
                        ?: ShelfLifePolicy.categoryForIngredient(name)
                    add(AiReceiptItem(name.take(30), category, quantity))
                }
            }
        }.take(30)
        if (parsed.isEmpty()) throw AiServiceException("小票中没有识别到可入库食材")
        return parsed
    }

    companion object {
        private val VALID_CATEGORIES = setOf(
            "蔬菜", "水果", "肉类", "海鲜", "蛋奶", "主食", "调味品", "其他"
        )
    }
}
