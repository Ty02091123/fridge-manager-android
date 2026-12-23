package com.fridge.fridgeapp

import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.recipe.MealPlanPlanner
import com.fridge.fridgeapp.recipe.RecipeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MealPlanPlannerTest {
    @Test
    fun combinesIngredientUsageAcrossMeals() {
        val tomatoEgg = requireNotNull(RecipeRepository.findById(1))
        val custard = requireNotNull(RecipeRepository.findById(3))
        val foods = listOf(
            Food(id = 1, name = "番茄", type = "蔬菜", count = 2, expireDate = "2999-12-31"),
            Food(id = 2, name = "鸡蛋", type = "蛋奶", count = 3, expireDate = "2999-12-31")
        )

        val plan = MealPlanPlanner.plan(listOf(tomatoEgg, custard), foods)

        assertFalse(plan.canCook)
        val eggShortage = plan.shortages.single { it.ingredientName == "鸡蛋" }
        assertEquals(4, eggShortage.required)
        assertEquals(3, eggShortage.available)
        assertTrue(plan.allocations.sumOf { it.amount } <= 5)
    }

    @Test
    fun scaledRecipeRoundsRequiredIngredientsUp() {
        val tomatoEgg = requireNotNull(RecipeRepository.findById(1))
        val scaled = tomatoEgg.scaledForServings(3)

        assertEquals(3, scaled.baseServings)
        assertEquals(listOf(3, 3), scaled.requiredIngredients.map { it.amount })
    }
}
