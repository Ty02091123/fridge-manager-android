package com.fridge.fridgeapp.backup

import androidx.room.withTransaction
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.database.CustomRecipeEntity
import com.fridge.fridgeapp.database.FavoriteRecipeEntity
import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.database.FoodEvent
import com.fridge.fridgeapp.database.FoodEventType
import com.fridge.fridgeapp.database.ShoppingItem
import org.json.JSONArray
import org.json.JSONObject

enum class RestoreMode { OVERWRITE, MERGE }

data class RestoreResult(
    val foodsAdded: Int,
    val foodsMerged: Int,
    val recipesAdded: Int,
    val eventsAdded: Int
)

object BackupManager {
    fun exportJson(database: AppDatabase): String {
        val foods = kotlinx.coroutines.runBlocking { database.foodDao().getAllFoodOnce() }
        val events = kotlinx.coroutines.runBlocking { database.foodEventDao().getAllOnce() }
        val shopping = kotlinx.coroutines.runBlocking { database.shoppingDao().getActiveOnce() }
        val recipes = kotlinx.coroutines.runBlocking { database.recipeDao().getAllOnce() }
        val favorites = kotlinx.coroutines.runBlocking {
            database.favoriteRecipeDao().getAllKeysOnce()
        }
        return JSONObject().apply {
            put("schemaVersion", 2)
            put("exportedAt", System.currentTimeMillis())
            put("foods", JSONArray(foods.map(::foodToJson)))
            put("events", JSONArray(events.map(::eventToJson)))
            put("shopping", JSONArray(shopping.map(::shoppingToJson)))
            put("customRecipes", JSONArray(recipes.map(::recipeToJson)))
            put("favoriteKeys", JSONArray(favorites))
        }.toString(2)
    }

    suspend fun importJson(
        database: AppDatabase,
        jsonText: String,
        mode: RestoreMode
    ): RestoreResult = database.withTransaction {
        val root = JSONObject(jsonText)
        val foods = root.optJSONArray("foods").toObjects().map(::foodFromJson)
        val events = root.optJSONArray("events").toObjects().map(::eventFromJson)
        val shopping = root.optJSONArray("shopping").toObjects().map(::shoppingFromJson)
        val recipes = root.optJSONArray("customRecipes").toObjects().map(::recipeFromJson)
        val favorites = root.optJSONArray("favoriteKeys").toStringList()

        if (mode == RestoreMode.OVERWRITE) {
            database.foodEventDao().deleteAll()
            database.shoppingDao().deleteAll()
            database.recipeDao().deleteAll()
            database.favoriteRecipeDao().deleteAll()
            database.foodDao().deleteAll()
            foods.forEach { database.foodDao().insertFood(it) }
            events.forEach { database.foodEventDao().insert(it) }
            shopping.forEach { database.shoppingDao().insert(it) }
            recipes.forEach { database.recipeDao().insert(it) }
            favorites.forEach {
                database.favoriteRecipeDao().insert(FavoriteRecipeEntity(it))
            }
            return@withTransaction RestoreResult(
                foodsAdded = foods.size,
                foodsMerged = 0,
                recipesAdded = recipes.size,
                eventsAdded = events.size
            )
        }

        val currentFoods = database.foodDao().getAllFoodOnce().toMutableList()
        var added = 0
        var merged = 0
        foods.forEach { incoming ->
            val index = currentFoods.indexOfFirst {
                it.name == incoming.name &&
                    it.type == incoming.type &&
                    it.expireDate == incoming.expireDate
            }
            if (index >= 0) {
                val existing = currentFoods[index]
                val updated = existing.copy(count = existing.count + incoming.count)
                database.foodDao().updateFood(updated)
                currentFoods[index] = updated
                merged++
            } else {
                val id = database.foodDao().insertFood(incoming.copy(id = 0)).toInt()
                currentFoods += incoming.copy(id = id)
                added++
            }
        }

        val existingEvents = database.foodEventDao().getAllOnce()
        val eventSignatures = existingEvents.map {
            "${it.foodName}|${it.type}|${it.quantity}|${it.occurredAt}"
        }.toMutableSet()
        var eventCount = 0
        events.forEach { incoming ->
            val signature =
                "${incoming.foodName}|${incoming.type}|${incoming.quantity}|${incoming.occurredAt}"
            if (eventSignatures.add(signature)) {
                database.foodEventDao().insert(incoming.copy(id = 0, dedupKey = null))
                eventCount++
            }
        }

        var shoppingCount = 0
        val activeShopping = database.shoppingDao().getActiveOnce().toMutableList()
        shopping.forEach { incoming ->
            val existing = activeShopping.firstOrNull { it.name == incoming.name }
            if (existing == null) {
                val id = database.shoppingDao().insert(incoming.copy(id = 0)).toInt()
                activeShopping += incoming.copy(id = id)
                shoppingCount++
            } else {
                val updated = existing.copy(quantity = existing.quantity + incoming.quantity)
                database.shoppingDao().update(updated)
            }
        }

        var recipeCount = 0
        val existingRecipes = database.recipeDao().getAllOnce().toMutableList()
        val recipeIdMap = mutableMapOf<Int, Int>()
        recipes.forEach { incoming ->
            val duplicate = existingRecipes.firstOrNull {
                it.name == incoming.name && it.steps == incoming.steps
            }
            if (duplicate != null) {
                recipeIdMap[incoming.id] = duplicate.id
            } else {
                val insertedId = database.recipeDao().insert(incoming.copy(id = 0)).toInt()
                recipeIdMap[incoming.id] = insertedId
                existingRecipes += incoming.copy(id = insertedId)
                recipeCount++
            }
        }
        val existingFavorites = database.favoriteRecipeDao().getAllKeysOnce().toSet()
        favorites.map { key ->
            if (key.startsWith("custom:")) {
                val oldRecipeId = key.removePrefix("custom:").toIntOrNull()
                val oldEntityId = oldRecipeId?.minus(CUSTOM_ID_OFFSET)
                val mapped = oldEntityId?.let(recipeIdMap::get)
                if (mapped != null) "custom:${CUSTOM_ID_OFFSET + mapped}" else key
            } else {
                key
            }
        }.filterNot { it in existingFavorites }.forEach {
            database.favoriteRecipeDao().insert(FavoriteRecipeEntity(it))
        }
        RestoreResult(added, merged, recipeCount, eventCount)
    }

    fun buildCsv(foods: List<Food>): String = buildString {
        append('\uFEFF')
        appendLine("编号,名称,分类,数量,过期日期")
        foods.forEach { food ->
            listOf(
                food.id.toString(),
                food.name,
                food.type,
                food.count.toString(),
                food.expireDate
            ).joinTo(this, ",") { escapeCsv(it) }
            appendLine()
        }
    }

    private fun escapeCsv(value: String): String {
        val safe = if (value.startsWith("=") || value.startsWith("+") ||
            value.startsWith("-") || value.startsWith("@")
        ) {
            "'$value"
        } else {
            value
        }
        return "\"${safe.replace("\"", "\"\"")}\""
    }

    private fun foodToJson(food: Food) = JSONObject().apply {
        put("id", food.id)
        put("name", food.name)
        put("type", food.type)
        put("count", food.count)
        put("expireDate", food.expireDate)
    }

    private fun foodFromJson(item: JSONObject) = Food(
        id = item.optInt("id"),
        name = item.optString("name"),
        type = item.optString("type"),
        count = item.optInt("count", 1).coerceAtLeast(1),
        expireDate = item.optString("expireDate")
    )

    private fun eventToJson(event: FoodEvent) = JSONObject().apply {
        put("foodId", event.foodId ?: JSONObject.NULL)
        put("foodName", event.foodName)
        put("category", event.category)
        put("type", event.type.name)
        put("quantity", event.quantity)
        put("occurredAt", event.occurredAt)
        put("source", event.source)
        put("note", event.note)
        put("dedupKey", event.dedupKey ?: JSONObject.NULL)
    }

    private fun eventFromJson(item: JSONObject) = FoodEvent(
        foodId = if (item.isNull("foodId")) null else item.optInt("foodId"),
        foodName = item.optString("foodName"),
        category = item.optString("category"),
        type = runCatching {
            FoodEventType.valueOf(item.optString("type"))
        }.getOrDefault(FoodEventType.STOCK_IN),
        quantity = item.optInt("quantity", 1).coerceAtLeast(1),
        occurredAt = item.optLong("occurredAt", System.currentTimeMillis()),
        source = item.optString("source"),
        note = item.optString("note"),
        dedupKey = if (item.isNull("dedupKey")) null else item.optString("dedupKey")
    )

    private fun shoppingToJson(item: ShoppingItem) = JSONObject().apply {
        put("name", item.name)
        put("category", item.category)
        put("quantity", item.quantity)
        put("sourceRecipe", item.sourceRecipe)
        put("createdAt", item.createdAt)
    }

    private fun shoppingFromJson(item: JSONObject) = ShoppingItem(
        name = item.optString("name"),
        category = item.optString("category"),
        quantity = item.optInt("quantity", 1).coerceAtLeast(1),
        sourceRecipe = item.optString("sourceRecipe"),
        createdAt = item.optLong("createdAt", System.currentTimeMillis())
    )

    private fun recipeToJson(item: CustomRecipeEntity) = JSONObject().apply {
        put("id", item.id)
        put("name", item.name)
        put("requiredIngredientsData", item.requiredIngredientsData)
        put("optionalIngredientsData", item.optionalIngredientsData)
        put("steps", item.steps)
        put("baseServings", item.baseServings)
        put("createdAt", item.createdAt)
        put("updatedAt", item.updatedAt)
    }

    private fun recipeFromJson(item: JSONObject) = CustomRecipeEntity(
        id = item.optInt("id"),
        name = item.optString("name"),
        requiredIngredientsData = item.optString("requiredIngredientsData"),
        optionalIngredientsData = item.optString("optionalIngredientsData"),
        steps = item.optString("steps"),
        baseServings = item.optInt("baseServings", 2).coerceAtLeast(1),
        createdAt = item.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = item.optLong("updatedAt", System.currentTimeMillis())
    )

    private fun JSONArray?.toObjects(): List<JSONObject> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optJSONObject(it) }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index ->
            optString(index).takeIf(String::isNotBlank)
        }
    }

    private const val CUSTOM_ID_OFFSET = 1000
}
