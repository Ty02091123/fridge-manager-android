package com.fridge.fridgeapp.provider

import android.net.Uri

object FoodProviderContract {
    const val AUTHORITY = "com.fridge.fridgeapp.provider"
    const val READ_PERMISSION = "com.fridge.fridgeapp.permission.READ_FOOD_DATA"
    const val WRITE_PERMISSION = "com.fridge.fridgeapp.permission.WRITE_FOOD_DATA"

    const val COLUMN_ID = "id"
    const val COLUMN_NAME = "name"
    const val COLUMN_TYPE = "type"
    const val COLUMN_COUNT = "count"
    const val COLUMN_EXPIRE_DATE = "expireDate"
    const val COLUMN_EVENT_ID = "id"
    const val COLUMN_EVENT_FOOD_ID = "foodId"
    const val COLUMN_EVENT_FOOD_NAME = "foodName"
    const val COLUMN_EVENT_CATEGORY = "category"
    const val COLUMN_EVENT_TYPE = "type"
    const val COLUMN_EVENT_QUANTITY = "quantity"
    const val COLUMN_EVENT_OCCURRED_AT = "occurredAt"
    const val COLUMN_EVENT_SOURCE = "source"
    const val COLUMN_EVENT_NOTE = "note"
    const val COLUMN_SHOPPING_ID = "id"
    const val COLUMN_SHOPPING_NAME = "name"
    const val COLUMN_SHOPPING_CATEGORY = "category"
    const val COLUMN_SHOPPING_QUANTITY = "quantity"
    const val COLUMN_SHOPPING_SOURCE_RECIPE = "sourceRecipe"
    const val COLUMN_SHOPPING_PURCHASED = "purchased"
    const val COLUMN_SHOPPING_PURCHASED_AT = "purchasedAt"

    val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/food")
    val EVENT_CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/food_events")
    val SHOPPING_CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/shopping")
    val SHOPPING_HISTORY_CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/shopping_history")

    val DEFAULT_PROJECTION = arrayOf(
        COLUMN_ID,
        COLUMN_NAME,
        COLUMN_TYPE,
        COLUMN_COUNT,
        COLUMN_EXPIRE_DATE
    )

    val DEFAULT_EVENT_PROJECTION = arrayOf(
        COLUMN_EVENT_ID,
        COLUMN_EVENT_FOOD_ID,
        COLUMN_EVENT_FOOD_NAME,
        COLUMN_EVENT_CATEGORY,
        COLUMN_EVENT_TYPE,
        COLUMN_EVENT_QUANTITY,
        COLUMN_EVENT_OCCURRED_AT,
        COLUMN_EVENT_SOURCE,
        COLUMN_EVENT_NOTE
    )

    val DEFAULT_SHOPPING_PROJECTION = arrayOf(
        COLUMN_SHOPPING_ID,
        COLUMN_SHOPPING_NAME,
        COLUMN_SHOPPING_CATEGORY,
        COLUMN_SHOPPING_QUANTITY,
        COLUMN_SHOPPING_SOURCE_RECIPE,
        COLUMN_SHOPPING_PURCHASED,
        COLUMN_SHOPPING_PURCHASED_AT
    )
}
