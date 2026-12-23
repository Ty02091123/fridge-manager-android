package com.fridge.fridgeapp

import com.fridge.fridgeapp.backup.BackupManager
import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.util.ShelfLifePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ShelfLifeAndCsvTest {
    @Test
    fun defaultShelfLifeAndIngredientCategoriesAreConsistent() {
        assertEquals("蔬菜", ShelfLifePolicy.categoryForIngredient("西红柿"))
        assertEquals("蛋奶", ShelfLifePolicy.categoryForIngredient("鸡蛋"))
        assertEquals("肉类", ShelfLifePolicy.categoryForIngredient("猪肉"))
        assertEquals(5, ShelfLifePolicy.defaultDays("蔬菜"))
        assertEquals(180, ShelfLifePolicy.defaultDays("调味品"))
    }

    @Test
    fun purchasedFoodGetsCategoryBasedExpiryDate() {
        val calendar = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 23, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        assertEquals("2026-12-28", ShelfLifePolicy.expiryDate("蔬菜", calendar))
    }

    @Test
    fun jsonCompatibleCsvStartsWithBomAndNeutralizesFormula() {
        val csv = BackupManager.buildCsv(
            listOf(Food(1, "=SUM(A1:A2)", "其他", 2, "2026-12-30"))
        )

        assertTrue(csv.startsWith('\uFEFF'))
        assertTrue(csv.contains("\"'=SUM(A1:A2)\""))
    }
}
