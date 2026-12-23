package com.fridge.fridgeapp.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "shopping_items")
data class ShoppingItem(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val category: String,
    val quantity: Int,
    val sourceRecipe: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val purchased: Boolean = false,
    val purchasedAt: Long? = null
)
