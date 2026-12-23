package com.fridge.fridgeapp.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FoodEventDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: FoodEvent): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(events: List<FoodEvent>): List<Long>

    @Query("SELECT * FROM food_events ORDER BY occurredAt DESC, id DESC")
    fun observeAll(): Flow<List<FoodEvent>>

    @Query("SELECT * FROM food_events ORDER BY occurredAt DESC, id DESC")
    suspend fun getAllOnce(): List<FoodEvent>

    @Query("SELECT * FROM food_events WHERE occurredAt >= :startAt ORDER BY occurredAt DESC, id DESC")
    suspend fun getSince(startAt: Long): List<FoodEvent>

    @Query("DELETE FROM food_events")
    suspend fun deleteAll()
}
