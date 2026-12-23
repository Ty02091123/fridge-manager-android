package com.fridge.dashboard.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object FoodDataSource {
    private const val AUTHORITY = "com.fridge.fridgeapp.provider"
    private val contentUri: Uri = Uri.parse("content://$AUTHORITY/food")
    private val eventUri: Uri = Uri.parse("content://$AUTHORITY/food_events")
    private val shoppingHistoryUri: Uri = Uri.parse("content://$AUTHORITY/shopping_history")

    suspend fun load(context: Context): List<FoodItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<FoodItem>()
        val cursor = context.contentResolver.query(
            contentUri,
            arrayOf("id", "name", "type", "count", "expireDate"),
            null,
            null,
            "expireDate ASC"
        ) ?: throw IllegalStateException("主 App 数据接口没有返回数据")

        cursor.use {
            val idIndex = it.getColumnIndexOrThrow("id")
            val nameIndex = it.getColumnIndexOrThrow("name")
            val typeIndex = it.getColumnIndexOrThrow("type")
            val countIndex = it.getColumnIndexOrThrow("count")
            val expireIndex = it.getColumnIndexOrThrow("expireDate")
            while (it.moveToNext()) {
                items += FoodItem(
                    id = it.getInt(idIndex),
                    name = it.getString(nameIndex),
                    type = it.getString(typeIndex),
                    count = it.getInt(countIndex),
                    expireDate = it.getString(expireIndex)
                )
            }
        }
        items
    }

    suspend fun loadEvents(context: Context): List<EventItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<EventItem>()
        val cursor = context.contentResolver.query(
            eventUri,
            arrayOf(
                "id", "foodName", "category", "type", "quantity",
                "occurredAt", "source", "note"
            ),
            null,
            null,
            "occurredAt DESC"
        ) ?: return@withContext emptyList()
        cursor.use {
            while (it.moveToNext()) {
                items += EventItem(
                    id = it.getLong(it.getColumnIndexOrThrow("id")),
                    foodName = it.getString(it.getColumnIndexOrThrow("foodName")),
                    category = it.getString(it.getColumnIndexOrThrow("category")),
                    type = it.getString(it.getColumnIndexOrThrow("type")),
                    quantity = it.getInt(it.getColumnIndexOrThrow("quantity")),
                    occurredAt = it.getLong(it.getColumnIndexOrThrow("occurredAt")),
                    source = it.getString(it.getColumnIndexOrThrow("source")),
                    note = it.getString(it.getColumnIndexOrThrow("note"))
                )
            }
        }
        items
    }

    suspend fun loadShoppingHistory(context: Context): List<ShoppingItem> =
        withContext(Dispatchers.IO) {
            val items = mutableListOf<ShoppingItem>()
            val cursor = context.contentResolver.query(
                shoppingHistoryUri,
                arrayOf(
                    "id", "name", "category", "quantity",
                    "sourceRecipe", "purchased", "purchasedAt"
                ),
                null,
                null,
                "id DESC"
            ) ?: return@withContext emptyList()
            cursor.use {
                while (it.moveToNext()) {
                    val purchasedAtIndex = it.getColumnIndex("purchasedAt")
                    items += ShoppingItem(
                        id = it.getInt(it.getColumnIndexOrThrow("id")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        category = it.getString(it.getColumnIndexOrThrow("category")),
                        quantity = it.getInt(it.getColumnIndexOrThrow("quantity")),
                        sourceRecipe = it.getString(it.getColumnIndexOrThrow("sourceRecipe")),
                        purchased = it.getInt(it.getColumnIndexOrThrow("purchased")) == 1,
                        purchasedAt = if (purchasedAtIndex >= 0 && !it.isNull(purchasedAtIndex)) {
                            it.getLong(purchasedAtIndex)
                        } else {
                            null
                        }
                    )
                }
            }
            items
        }

    suspend fun deleteExpired(context: Context, today: String): Int =
        withContext(Dispatchers.IO) {
            context.contentResolver.delete(
                contentUri,
                "expireDate < ?",
                arrayOf(today)
            )
        }
}
