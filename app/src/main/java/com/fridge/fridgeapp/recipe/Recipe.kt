package com.fridge.fridgeapp.recipe

data class IngredientRequirement(
    val name: String,
    val aliases: List<String>,
    val amount: Int = 1
)

data class Recipe(
    val id: Int,
    val name: String,
    val requiredIngredients: List<IngredientRequirement>,
    val optionalIngredients: List<IngredientRequirement>,
    val steps: String,
    val baseServings: Int = 2,
    val isCustom: Boolean = false,
    val isFavorite: Boolean = false
) {
    val recipeKey: String
        get() = if (isCustom) "custom:$id" else "builtin:$id"

    fun scaledForServings(targetServings: Int): Recipe {
        val base = baseServings.coerceAtLeast(1)
        val target = targetServings.coerceAtLeast(1)
        if (base == target) return this
        fun scale(requirement: IngredientRequirement): IngredientRequirement {
            val scaled = kotlin.math.ceil(
                requirement.amount.toDouble() * target / base
            ).toInt().coerceAtLeast(1)
            return requirement.copy(amount = scaled)
        }
        return copy(
            requiredIngredients = requiredIngredients.map(::scale),
            optionalIngredients = optionalIngredients.map(::scale),
            baseServings = target
        )
    }
}

data class RecipeRecommendation(
    val recipe: Recipe,
    val matchedIngredients: List<String>,
    val partialIngredients: List<String>,
    val missingIngredients: List<String>,
    val excludedIngredients: List<String>,
    val score: Double,
    val usesExpiringFood: Boolean
)
