package com.fridge.fridgeapp.repository

import androidx.room.withTransaction
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.database.FoodEvent
import com.fridge.fridgeapp.database.FoodEventType
import com.fridge.fridgeapp.database.ShoppingItem
import com.fridge.fridgeapp.recipe.IngredientShortage
import com.fridge.fridgeapp.recipe.MealPlan
import com.fridge.fridgeapp.recipe.MealPlanPlanner
import com.fridge.fridgeapp.recipe.Recipe
import com.fridge.fridgeapp.recipe.RecipeCookingPlan
import com.fridge.fridgeapp.recipe.RecipeCookingPlanner
import com.fridge.fridgeapp.util.ShelfLifePolicy

class InventoryRepository(private val database: AppDatabase) {
    private val foodDao = database.foodDao()
    private val eventDao = database.foodEventDao()
    private val shoppingDao = database.shoppingDao()

    suspend fun addFood(food: Food, source: String = "手动添加"): Int =
        database.withTransaction {
            val id = foodDao.insertFood(food.copy(id = 0)).toInt()
            eventDao.insert(
                event(
                    food.copy(id = id),
                    FoodEventType.STOCK_IN,
                    food.count.coerceAtLeast(1),
                    source
                )
            )
            id
        }

    suspend fun updateFood(previous: Food, updated: Food, source: String = "编辑库存") {
        database.withTransaction {
            foodDao.updateFood(updated)
            val delta = updated.count - previous.count
            if (delta > 0) {
                eventDao.insert(
                    event(updated, FoodEventType.STOCK_IN, delta, source)
                )
            } else if (delta < 0) {
                eventDao.insert(
                    event(updated, FoodEventType.MANUAL_CONSUMED, -delta, source)
                )
            }
        }
    }

    suspend fun adjustCount(foodId: Int, delta: Int, source: String = "快速调整"): Boolean =
        database.withTransaction {
            val food = foodDao.getFoodOnce(foodId) ?: return@withTransaction false
            val next = food.count + delta
            if (next <= 0) {
                foodDao.deleteFood(food)
                eventDao.insert(
                    event(food, FoodEventType.MANUAL_CONSUMED, food.count, source)
                )
            } else {
                foodDao.updateFood(food.copy(count = next))
                eventDao.insert(
                    event(
                        food,
                        if (delta > 0) FoodEventType.STOCK_IN else FoodEventType.MANUAL_CONSUMED,
                        kotlin.math.abs(delta),
                        source
                    )
                )
            }
            true
        }

    suspend fun consumeLast(food: Food, source: String = "标记已吃完") {
        database.withTransaction {
            foodDao.deleteFood(food)
            eventDao.insert(
                event(food, FoodEventType.MANUAL_CONSUMED, food.count.coerceAtLeast(1), source)
            )
        }
    }

    suspend fun discard(food: Food, expired: Boolean, source: String = "手动处理") {
        database.withTransaction {
            foodDao.deleteFood(food)
            eventDao.insert(
                event(
                    food,
                    if (expired) {
                        FoodEventType.DISCARDED_EXPIRED
                    } else {
                        FoodEventType.DISCARDED_MANUAL
                    },
                    food.count.coerceAtLeast(1),
                    source
                )
            )
        }
    }

    suspend fun deleteWithoutEvent(food: Food) {
        foodDao.deleteFood(food)
    }

    suspend fun restoreFood(food: Food, source: String = "撤销删除"): Int =
        database.withTransaction {
            val id = foodDao.insertFood(food.copy(id = 0)).toInt()
            eventDao.insert(
                event(
                    food.copy(id = id),
                    FoodEventType.RESTORED,
                    food.count.coerceAtLeast(1),
                    source
                )
            )
            id
        }

    suspend fun addShoppingItem(
        name: String,
        category: String,
        quantity: Int,
        sourceRecipe: String = ""
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || quantity <= 0) return
        database.withTransaction {
            val existing = shoppingDao.findActiveByName(cleanName)
            if (existing == null) {
                shoppingDao.insert(
                    ShoppingItem(
                        name = cleanName,
                        category = category,
                        quantity = quantity,
                        sourceRecipe = sourceRecipe
                    )
                )
            } else {
                shoppingDao.update(existing.copy(quantity = existing.quantity + quantity))
            }
        }
    }

    suspend fun addShortagesToShopping(recipeName: String, shortages: List<IngredientShortage>) {
        shortages.forEach { shortage ->
            val missing = (shortage.required - shortage.available).coerceAtLeast(1)
            addShoppingItem(
                name = shortage.ingredientName,
                category = ShelfLifePolicy.categoryForIngredient(shortage.ingredientName),
                quantity = missing,
                sourceRecipe = recipeName
            )
        }
    }

    suspend fun purchaseShoppingItem(itemId: Int): Food? =
        database.withTransaction {
            val item = shoppingDao.getById(itemId) ?: return@withTransaction null
            if (item.purchased) return@withTransaction null
            val category = item.category.ifBlank {
                ShelfLifePolicy.categoryForIngredient(item.name)
            }
            val food = Food(
                name = item.name,
                type = category,
                count = item.quantity.coerceAtLeast(1),
                expireDate = ShelfLifePolicy.expiryDate(category)
            )
            val foodId = foodDao.insertFood(food).toInt()
            val inserted = food.copy(id = foodId)
            eventDao.insert(
                event(inserted, FoodEventType.STOCK_IN, inserted.count, "购物清单入库")
            )
            shoppingDao.update(
                item.copy(purchased = true, purchasedAt = System.currentTimeMillis())
            )
            inserted
        }

    suspend fun removeShoppingItem(item: ShoppingItem) {
        shoppingDao.delete(item)
    }

    suspend fun cookRecipe(recipe: Recipe, source: String = "菜谱烹饪"): RecipeCookingPlan =
        database.withTransaction {
            val foods = foodDao.getAllFoodOnce()
            val plan = RecipeCookingPlanner.plan(recipe, foods)
            if (plan.canCook) {
                val foodById = foods.associateBy { it.id }
                plan.allocations.forEach { allocation ->
                    val food = checkNotNull(foodById[allocation.foodId])
                    val remaining = (food.count - allocation.amount).coerceAtLeast(0)
                    if (remaining == 0) {
                        foodDao.deleteFood(food)
                    } else {
                        foodDao.updateFood(food.copy(count = remaining))
                    }
                    eventDao.insert(
                        event(
                            food,
                            FoodEventType.COOK_CONSUMED,
                            allocation.amount,
                            source,
                            "菜谱：${recipe.name}"
                        )
                    )
                }
            }
            plan
        }

    suspend fun cookRecipes(recipes: List<Recipe>, source: String = "AI 膳食规划"): MealPlan =
        database.withTransaction {
            val foods = foodDao.getAllFoodOnce()
            val plan = MealPlanPlanner.plan(recipes, foods)
            if (plan.canCook) {
                val remainingById = foods.associate { it.id to it.count }.toMutableMap()
                val foodById = foods.associateBy { it.id }
                plan.allocations.forEach { allocation ->
                    val food = checkNotNull(foodById[allocation.foodId])
                    val remaining = ((remainingById[food.id] ?: 0) - allocation.amount)
                        .coerceAtLeast(0)
                    remainingById[food.id] = remaining
                    if (remaining == 0) {
                        foodDao.deleteFood(food)
                    } else {
                        foodDao.updateFood(food.copy(count = remaining))
                    }
                    eventDao.insert(
                        event(
                            food,
                            FoodEventType.COOK_CONSUMED,
                            allocation.amount,
                            source,
                            "AI 组合菜谱"
                        )
                    )
                }
            }
            plan
        }

    suspend fun cleanupExpired(today: String, source: String = "过期清理"): Int =
        database.withTransaction {
            val expired = foodDao.getExpiredBefore(today)
            expired.forEach { food ->
                foodDao.deleteFood(food)
                eventDao.insert(
                    event(
                        food,
                        FoodEventType.DISCARDED_EXPIRED,
                        food.count.coerceAtLeast(1),
                        source,
                        dedupKey = "cleanup:${food.id}:$today"
                    )
                )
            }
            expired.size
        }

    private fun event(
        food: Food,
        type: FoodEventType,
        quantity: Int,
        source: String,
        note: String = "",
        dedupKey: String? = null
    ) = FoodEvent(
        foodId = food.id.takeIf { it > 0 },
        foodName = food.name,
        category = food.type.ifBlank { ShelfLifePolicy.categoryForIngredient(food.name) },
        type = type,
        quantity = quantity.coerceAtLeast(1),
        source = source,
        note = note,
        dedupKey = dedupKey
    )
}
