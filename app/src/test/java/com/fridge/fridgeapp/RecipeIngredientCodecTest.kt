package com.fridge.fridgeapp

import com.fridge.fridgeapp.recipe.IngredientRequirement
import com.fridge.fridgeapp.recipe.RecipeIngredientCodec
import org.junit.Assert.assertEquals
import org.junit.Test

class RecipeIngredientCodecTest {
    @Test
    fun encodesAndDecodesAliasesAndAmounts() {
        val original = listOf(
            IngredientRequirement("番茄", listOf("番茄", "西红柿"), 2),
            IngredientRequirement("鸡蛋", listOf("鸡蛋", "蛋"), 3)
        )

        assertEquals(original, RecipeIngredientCodec.decode(RecipeIngredientCodec.encode(original)))
    }

    @Test
    fun parsesCommonUserInputSeparators() {
        val parsed = RecipeIngredientCodec.parseUserInput(
            "番茄:2\n鸡蛋 × 3\n青椒：1\n无效行"
        )

        assertEquals(3, parsed.size)
        assertEquals(listOf(2, 3, 1), parsed.map { it.amount })
        assertEquals(listOf("番茄", "鸡蛋", "青椒"), parsed.map { it.name })
    }
}
