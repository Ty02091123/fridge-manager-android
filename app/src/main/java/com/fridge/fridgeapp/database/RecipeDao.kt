package com.fridge.fridgeapp.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RecipeDao {
    @Query("SELECT * FROM custom_recipes ORDER BY updatedAt DESC, id DESC")
    fun observeAll(): Flow<List<CustomRecipeEntity>>

    @Query("SELECT * FROM custom_recipes ORDER BY updatedAt DESC, id DESC")
    suspend fun getAllOnce(): List<CustomRecipeEntity>

    @Query("SELECT * FROM custom_recipes WHERE id = :id")
    suspend fun getById(id: Int): CustomRecipeEntity?

    @Insert
    suspend fun insert(item: CustomRecipeEntity): Long

    @Update
    suspend fun update(item: CustomRecipeEntity)

    @Delete
    suspend fun delete(item: CustomRecipeEntity)

    @Query("DELETE FROM custom_recipes")
    suspend fun deleteAll()
}

@Dao
interface FavoriteRecipeDao {
    @Query("SELECT recipeKey FROM favorite_recipes")
    fun observeAllKeys(): Flow<List<String>>

    @Query("SELECT recipeKey FROM favorite_recipes")
    suspend fun getAllKeysOnce(): List<String>

    @Insert
    suspend fun insert(item: FavoriteRecipeEntity)

    @Query("DELETE FROM favorite_recipes WHERE recipeKey = :recipeKey")
    suspend fun deleteByKey(recipeKey: String)

    @Query("DELETE FROM favorite_recipes")
    suspend fun deleteAll()
}
