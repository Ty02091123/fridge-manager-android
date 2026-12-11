package com.fridge.fridgeapp.recipe

import com.fridge.fridgeapp.database.Food

data class CookingAllocation(
    val ingredientName: String,
    val foodId: Int,
    val foodName: String,
    val amount: Int
)

data class IngredientShortage(
    val ingredientName: String,
    val required: Int,
    val available: Int
)

data class RecipeCookingPlan(
    val recipe: Recipe,
    val allocations: List<CookingAllocation>,
    val shortages: List<IngredientShortage>
) {
    val canCook: Boolean
        get() = shortages.isEmpty()
}

object RecipeCookingPlanner {
    fun plan(recipe: Recipe, foods: List<Food>): RecipeCookingPlan {
        val remainingById = foods
            .filter { it.count > 0 }
            .associate { it.id to it.count }
            .toMutableMap()
        val allocations = mutableListOf<CookingAllocation>()
        val shortages = mutableListOf<IngredientShortage>()

        recipe.requiredIngredients.forEach { requirement ->
            val matchingFoods = foods
                .filter {
                    (remainingById[it.id] ?: 0) > 0 &&
                        IngredientMatcher.matches(requirement, it.name)
                }
                .sortedBy { it.expireDate }
            val available = matchingFoods.sumOf { remainingById[it.id] ?: 0 }

            if (available < requirement.amount) {
                shortages += IngredientShortage(
                    ingredientName = requirement.name,
                    required = requirement.amount,
                    available = available
                )
            }

            var needed = requirement.amount.coerceAtMost(available)
            for (food in matchingFoods) {
                if (needed == 0) break
                val remaining = remainingById[food.id] ?: 0
                val amount = needed.coerceAtMost(remaining)
                if (amount > 0) {
                    allocations += CookingAllocation(
                        ingredientName = requirement.name,
                        foodId = food.id,
                        foodName = food.name,
                        amount = amount
                    )
                    remainingById[food.id] = remaining - amount
                    needed -= amount
                }
            }
        }

        return RecipeCookingPlan(recipe, allocations, shortages)
    }
}
