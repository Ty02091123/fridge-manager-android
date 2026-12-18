package com.fridge.fridgeapp.recipe

object IngredientMatcher {
    fun matches(requirement: IngredientRequirement, foodName: String): Boolean {
        val normalizedFood = foodName.trim().lowercase()
        return requirement.aliases.any { alias ->
            val normalizedAlias = alias.trim().lowercase()
            when {
                normalizedFood.isEmpty() || normalizedAlias.isEmpty() -> false
                // “蛋”“肉”这类单字别名只做精确匹配，避免把“蛋白粉”误认为鸡蛋。
                normalizedAlias.length == 1 -> normalizedFood == normalizedAlias
                else -> normalizedFood.contains(normalizedAlias) ||
                    (normalizedFood.length >= 2 &&
                        normalizedAlias.contains(normalizedFood))
            }
        }
    }
}
