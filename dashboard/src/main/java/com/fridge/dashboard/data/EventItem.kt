package com.fridge.dashboard.data

data class EventItem(
    val id: Long,
    val foodName: String,
    val category: String,
    val type: String,
    val quantity: Int,
    val occurredAt: Long,
    val source: String,
    val note: String
)

data class ShoppingItem(
    val id: Int,
    val name: String,
    val category: String,
    val quantity: Int,
    val sourceRecipe: String,
    val purchased: Boolean,
    val purchasedAt: Long?
)
