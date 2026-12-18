package com.fridge.fridgeapp

import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.recipe.RecipeCookingPlanner
import com.fridge.fridgeapp.recipe.RecipeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class RecipeCookingPlannerTest {
    private val tomatoEgg = requireNotNull(RecipeRepository.findById(1))

    @Test
    fun buildsPlanUsingExpiringFoodFirst() {
        val foods = listOf(
            food(1, "西红柿", 2, "2999-12-31"),
            food(2, "鸡蛋", 1, dateAfterDays(1)),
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

    @Test
    fun expiredFoodIsNeverAllocated() {
        val plan = RecipeCookingPlanner.plan(
            tomatoEgg,
            listOf(
                food(1, "西红柿", 2, "2999-12-31"),
                food(2, "鸡蛋", 2, "2000-01-01")
            )
        )

        assertFalse(plan.canCook)
        assertTrue(plan.allocations.none { it.foodId == 2 })
        val eggShortage = plan.shortages.single { it.ingredientName == "鸡蛋" }
        assertEquals(0, eggShortage.available)
        assertEquals(2, eggShortage.excludedAvailable)
    }

    private fun food(id: Int, name: String, count: Int, expireDate: String) = Food(
        id = id,
        name = name,
        type = "测试",
        count = count,
        expireDate = expireDate
    )

    private fun dateAfterDays(days: Int): String {
        val calendar = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, days)
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(calendar.time)
    }
}
