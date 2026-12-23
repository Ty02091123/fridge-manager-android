package com.fridge.fridgeapp.recipe

import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.util.ExpiryUtils

data class MealPlan(
    val recipes: List<Recipe>,
    val allocations: List<CookingAllocation>,
    val shortages: List<IngredientShortage>
) {
    val canCook: Boolean
        get() = shortages.isEmpty()
}

object MealPlanPlanner {
    fun plan(recipes: List<Recipe>, foods: List<Food>): MealPlan {
        val remaining = foods.associate { it.id to it.count }.toMutableMap()
        val allocations = mutableListOf<CookingAllocation>()

        recipes.forEach { recipe ->
            val currentFoods = foods.map { food ->
                food.copy(count = remaining[food.id] ?: 0)
            }
            val plan = RecipeCookingPlanner.plan(recipe, currentFoods)
            plan.allocations.forEach { allocation ->
                allocations += allocation
                remaining[allocation.foodId] =
                    (remaining[allocation.foodId] ?: 0) - allocation.amount
            }
        }

        val shortages = recipes
            .flatMap { it.requiredIngredients }
            .groupBy { it.name }
            .mapNotNull { (name, requirements) ->
                val required = requirements.sumOf { it.amount }
                val aliases = requirements.flatMap { it.aliases }.distinct()
                val matcher = IngredientRequirement(name, aliases, required)
                val matching = foods.filter {
                    it.count > 0 && IngredientMatcher.matches(matcher, it.name)
                }
                val available = matching
                    .filter {
                        val days = ExpiryUtils.daysUntilExpiry(it.expireDate)
                        days != null && days >= 0
                    }
                    .sumOf { it.count }
                if (available >= required) {
                    null
                } else {
                    IngredientShortage(
                        ingredientName = name,
                        required = required,
                        available = available,
                        excludedAvailable = matching
                            .filterNot {
                                val days = ExpiryUtils.daysUntilExpiry(it.expireDate)
                                days != null && days >= 0
                            }
                            .sumOf { it.count }
                    )
                }
            }
        return MealPlan(recipes, allocations, shortages)
    }
}
