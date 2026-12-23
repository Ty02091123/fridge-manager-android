package com.fridge.fridgeapp.ai

data class AiMealSelection(
    val recipeId: Int,
    val servings: Int,
    val reason: String
)

data class AiMealPlan(
    val summary: String,
    val meals: List<AiMealSelection>,
    val notes: String
)

data class AiRecipeDraft(
    val name: String,
    val requiredIngredients: List<String>,
    val optionalIngredients: List<String>,
    val steps: String,
    val baseServings: Int
)

data class AiReceiptItem(
    val name: String,
    val category: String,
    val quantity: Int
)
