package com.fridge.fridgeapp.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "custom_recipes")
data class CustomRecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val requiredIngredientsData: String,
    val optionalIngredientsData: String,
    val steps: String,
    val baseServings: Int = 2,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "favorite_recipes")
data class FavoriteRecipeEntity(
    @PrimaryKey val recipeKey: String,
    val createdAt: Long = System.currentTimeMillis()
)
