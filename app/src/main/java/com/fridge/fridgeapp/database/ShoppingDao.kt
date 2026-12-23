package com.fridge.fridgeapp.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ShoppingDao {
    @Query("SELECT * FROM shopping_items WHERE purchased = 0 ORDER BY createdAt DESC")
    fun observeActive(): Flow<List<ShoppingItem>>

    @Query("SELECT * FROM shopping_items WHERE purchased = 0 ORDER BY createdAt DESC")
    suspend fun getActiveOnce(): List<ShoppingItem>

    @Query("SELECT * FROM shopping_items ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<ShoppingItem>

    @Query("SELECT * FROM shopping_items WHERE id = :id")
    suspend fun getById(id: Int): ShoppingItem?

    @Query("SELECT * FROM shopping_items WHERE purchased = 0 AND name = :name LIMIT 1")
    suspend fun findActiveByName(name: String): ShoppingItem?

    @Insert
    suspend fun insert(item: ShoppingItem): Long

    @Update
    suspend fun update(item: ShoppingItem)

    @Delete
    suspend fun delete(item: ShoppingItem)

    @Query("DELETE FROM shopping_items WHERE purchased = 1")
    suspend fun clearPurchased()

    @Query("DELETE FROM shopping_items")
    suspend fun deleteAll()
}
