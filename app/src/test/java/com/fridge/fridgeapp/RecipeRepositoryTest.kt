package com.fridge.fridgeapp

import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.recipe.RecipeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class RecipeRepositoryTest {
    @Test
    fun recommendsRecipeWithAllRequiredIngredients() {
        val foods = listOf(
            food("西红柿", "2999-12-31", 2),
            food("鸡蛋", "2999-12-31", 2)
        )

        val recommendations = RecipeRepository.recommend(foods)
        val tomatoEgg = recommendations.first { it.recipe.name == "番茄炒鸡蛋" }

        assertTrue(tomatoEgg.missingIngredients.isEmpty())
        assertTrue(tomatoEgg.partialIngredients.isEmpty())
        assertTrue(tomatoEgg.score > 0.9)
    }

    @Test
    fun aliasesAreMatched() {
        val recommendations = RecipeRepository.recommend(
            listOf(
                food("马铃薯", "2999-12-31"),
                food("柿子椒", "2999-12-31")
            )
        )

        val potatoRecipe = recommendations.first { it.recipe.name == "青椒土豆丝" }
        assertEquals(listOf("青椒", "土豆"), potatoRecipe.matchedIngredients)
    }

    @Test
    fun quantitiesFromDifferentAliasesAreCombined() {
        val recommendations = RecipeRepository.recommend(
            listOf(
                food("西红柿", "2999-12-31"),
                food("番茄", "2999-12-31"),
                food("鸡蛋", "2999-12-31", 2)
            )
        )

        val tomatoEgg = recommendations.first { it.recipe.id == 1 }
        assertTrue(tomatoEgg.missingIngredients.isEmpty())
    }

    @Test
    fun insufficientQuantityIsReportedAsPartial() {
        val recommendations = RecipeRepository.recommend(
            listOf(
                food("番茄", "2999-12-31", 1),
                food("鸡蛋", "2999-12-31", 2)
            )
        )

        val tomatoEgg = recommendations.first { it.recipe.id == 1 }
        assertEquals(listOf("番茄"), tomatoEgg.partialIngredients)
        assertEquals(listOf("番茄"), tomatoEgg.missingIngredients)
        assertTrue(tomatoEgg.score < 0.9)
    }

    @Test
    fun expiredIngredientIsExcludedFromRecommendation() {
        val recommendations = RecipeRepository.recommend(
            listOf(food("鸡蛋", "2000-01-01", 2))
        )

        assertTrue(recommendations.none { it.recipe.id == 1 })
        assertTrue(recommendations.none { it.recipe.id == 3 })
    }

    @Test
    fun expiredStockIsShownAsExcludedAndDoesNotEarnExpiryBonus() {
        val recommendations = RecipeRepository.recommend(
            listOf(
                food("番茄", "2999-12-31", 2),
                food("鸡蛋", "2000-01-01", 2)
            )
        )

        val tomatoEgg = recommendations.first { it.recipe.id == 1 }
        assertEquals(listOf("鸡蛋"), tomatoEgg.excludedIngredients)
        assertEquals(listOf("鸡蛋"), tomatoEgg.missingIngredients)
        assertFalse(tomatoEgg.usesExpiringFood)
    }

    @Test
    fun expiringIngredientIsMarkedForPriority() {
        val recommendations = RecipeRepository.recommend(
            listOf(food("鸡蛋", dateAfterDays(1), 2))
        )

        assertTrue(recommendations.first { it.recipe.id == 3 }.usesExpiringFood)
    }

    @Test
    fun singleCharacterAliasDoesNotMatchUnrelatedFoodName() {
        val recommendations = RecipeRepository.recommend(
            listOf(
                food("蛋白粉", "2999-12-31", 10),
                food("鸡", "2999-12-31", 10)
            )
        )

        assertTrue(recommendations.none { recommendation ->
            recommendation.recipe.requiredIngredients.any { it.name == "鸡蛋" }
        })
    }

    @Test
    fun emptyInventoryHasNoRecommendations() {
        assertTrue(RecipeRepository.recommend(emptyList()).isEmpty())
    }

    private fun food(name: String, expireDate: String, count: Int = 1) = Food(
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
