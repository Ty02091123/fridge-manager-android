package com.fridge.fridgeapp

import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.recipe.RecipeCookingPlanner
import com.fridge.fridgeapp.recipe.RecipeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeCookingPlannerTest {
    private val tomatoEgg = requireNotNull(RecipeRepository.findById(1))

    @Test
    fun buildsPlanUsingExpiringFoodFirst() {
        val foods = listOf(
            food(1, "西红柿", 2, "2999-12-31"),
            food(2, "鸡蛋", 1, "2026-12-12"),
            food(3, "鸡蛋", 2, "2999-12-31")
        )

        val plan = RecipeCookingPlanner.plan(tomatoEgg, foods)

        assertTrue(plan.canCook)
        val eggAllocations = plan.allocations.filter { it.ingredientName == "鸡蛋" }
        assertEquals(listOf(2, 3), eggAllocations.map { it.foodId })
        assertEquals(listOf(1, 1), eggAllocations.map { it.amount })
    }

    @Test
    fun reportsShortageWhenInventoryIsInsufficient() {
        val plan = RecipeCookingPlanner.plan(
            tomatoEgg,
            listOf(
                food(1, "西红柿", 1, "2999-12-31"),
                food(2, "鸡蛋", 2, "2999-12-31")
            )
        )

        assertFalse(plan.canCook)
        assertEquals("番茄", plan.shortages.single().ingredientName)
        assertEquals(1, plan.shortages.single().available)
    }

    private fun food(id: Int, name: String, count: Int, expireDate: String) = Food(
        id = id,
        name = name,
        type = "测试",
        count = count,
        expireDate = expireDate
    )
}
