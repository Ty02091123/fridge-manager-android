package com.fridge.fridgeapp.recipe

object IngredientMatcher {
    fun matches(requirement: IngredientRequirement, foodName: String): Boolean {
        val normalizedFood = foodName.trim().lowercase()
        return requirement.aliases.any { alias ->
            val normalizedAlias = alias.trim().lowercase()
            normalizedFood.contains(normalizedAlias) || normalizedAlias.contains(normalizedFood)
        }
    }
}
