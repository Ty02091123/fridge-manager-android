package com.fridge.fridgeapp.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class FoodEventType {
    STOCK_IN,
    COOK_CONSUMED,
    MANUAL_CONSUMED,
    DISCARDED_EXPIRED,
    DISCARDED_MANUAL,
    RESTORED
}

@Entity(
    tableName = "food_events",
    indices = [Index(value = ["dedupKey"], unique = true)]
)
data class FoodEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val foodId: Int?,
    val foodName: String,
    val category: String,
    val type: FoodEventType,
    val quantity: Int,
    val occurredAt: Long = System.currentTimeMillis(),
    val source: String,
    val note: String = "",
    val dedupKey: String? = null
)
