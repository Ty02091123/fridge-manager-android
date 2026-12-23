package com.fridge.fridgeapp.provider

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.UriMatcher
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.database.FoodEvent
import com.fridge.fridgeapp.database.ShoppingItem
import com.fridge.fridgeapp.repository.InventoryRepository
import com.fridge.fridgeapp.util.ExpiryUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class FoodContentProvider : ContentProvider() {
    private val matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
        addURI(FoodProviderContract.AUTHORITY, "food", FOOD)
        addURI(FoodProviderContract.AUTHORITY, "food/#", FOOD_ID)
        addURI(FoodProviderContract.AUTHORITY, "food_events", EVENTS)
        addURI(FoodProviderContract.AUTHORITY, "shopping", SHOPPING)
        addURI(FoodProviderContract.AUTHORITY, "shopping_history", SHOPPING_HISTORY)
    }

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val context = checkNotNull(context)
        val database = AppDatabase.getInstance(context)
        return runBlocking(Dispatchers.IO) {
            when (matcher.match(uri)) {
                FOOD -> database.foodDao().getAllFoodOnce().toCursor(projection)
                FOOD_ID -> {
                    val id = ContentUris.parseId(uri).toInt()
                    listOfNotNull(database.foodDao().getFoodOnce(id))
                        .toCursor(projection)
                }
                EVENTS -> database.foodEventDao().getAllOnce().toEventCursor(projection)
                SHOPPING ->
                    database.shoppingDao().getActiveOnce().toShoppingCursor(projection)
                SHOPPING_HISTORY ->
                    database.shoppingDao().getAllOnce().toShoppingCursor(projection)
                else -> throw IllegalArgumentException("Unsupported URI: $uri")
            }
        }
    }

    override fun getType(uri: Uri): String {
        return when (matcher.match(uri)) {
            FOOD -> "vnd.android.cursor.dir/vnd.${FoodProviderContract.AUTHORITY}.food"
            FOOD_ID -> "vnd.android.cursor.item/vnd.${FoodProviderContract.AUTHORITY}.food"
            EVENTS -> "vnd.android.cursor.dir/vnd.${FoodProviderContract.AUTHORITY}.events"
            SHOPPING -> "vnd.android.cursor.dir/vnd.${FoodProviderContract.AUTHORITY}.shopping"
            SHOPPING_HISTORY ->
                "vnd.android.cursor.dir/vnd.${FoodProviderContract.AUTHORITY}.shopping_history"
            else -> throw IllegalArgumentException("Unsupported URI: $uri")
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        require(matcher.match(uri) == FOOD) { "Insert is only supported on the food collection" }
        val food = checkNotNull(values).toFood(id = 0)
        val id = runBlocking(Dispatchers.IO) {
            InventoryRepository(AppDatabase.getInstance(checkNotNull(context)))
                .addFood(food)
        }
        val result = ContentUris.withAppendedId(FoodProviderContract.CONTENT_URI, id.toLong())
        notifyChange(result)
        return result
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int {
        require(matcher.match(uri) == FOOD_ID) { "An item URI is required for update" }
        val id = ContentUris.parseId(uri).toInt()
        val context = checkNotNull(context)
        return runBlocking(Dispatchers.IO) {
            val database = AppDatabase.getInstance(context)
            val previous = database.foodDao().getFoodOnce(id) ?: return@runBlocking 0
            InventoryRepository(database).updateFood(
                previous,
                checkNotNull(values).toFood(id),
                "伴生看板修改"
            )
            1
        }.also { if (it > 0) notifyChange(uri) }
    }

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int {
        val context = checkNotNull(context)
        val deleted = runBlocking(Dispatchers.IO) {
            val database = AppDatabase.getInstance(context)
            val dao = database.foodDao()
            val repository = InventoryRepository(database)
            when {
                matcher.match(uri) == FOOD_ID -> {
                    val food = dao.getFoodOnce(ContentUris.parseId(uri).toInt())
                    if (food == null) 0 else {
                        repository.discard(food, ExpiryUtils.isExpired(food.expireDate))
                        1
                    }
                }
                matcher.match(uri) == FOOD &&
                    selection.equals(EXPIRED_SELECTION, ignoreCase = true) -> {
                    val today = selectionArgs?.firstOrNull() ?: ExpiryUtils.todayText()
                    repository.cleanupExpired(today, "伴生看板清理")
                }
                else -> throw UnsupportedOperationException(
                    "Use an item URI or the supported expired-food selection"
                )
            }
        }
        if (deleted > 0) notifyChange(uri)
        return deleted
    }

    private fun notifyChange(uri: Uri) {
        context?.contentResolver?.notifyChange(uri, null)
    }

    private fun List<Food>.toCursor(projection: Array<out String>?): Cursor {
        val columns = projection ?: FoodProviderContract.DEFAULT_PROJECTION
        val cursor = MatrixCursor(columns)
        forEach { food ->
            cursor.addRow(
                columns.map { column ->
                    when (column) {
                        FoodProviderContract.COLUMN_ID -> food.id
                        FoodProviderContract.COLUMN_NAME -> food.name
                        FoodProviderContract.COLUMN_TYPE -> food.type
                        FoodProviderContract.COLUMN_COUNT -> food.count
                        FoodProviderContract.COLUMN_EXPIRE_DATE -> food.expireDate
                        else -> null
                    }
                }.toTypedArray()
            )
        }
        return cursor
    }

    private fun List<FoodEvent>.toEventCursor(projection: Array<out String>?): Cursor {
        val columns = projection ?: FoodProviderContract.DEFAULT_EVENT_PROJECTION
        val cursor = MatrixCursor(columns)
        forEach { event ->
            cursor.addRow(
                columns.map { column ->
                    when (column) {
                        FoodProviderContract.COLUMN_EVENT_ID -> event.id
                        FoodProviderContract.COLUMN_EVENT_FOOD_ID -> event.foodId
                        FoodProviderContract.COLUMN_EVENT_FOOD_NAME -> event.foodName
                        FoodProviderContract.COLUMN_EVENT_CATEGORY -> event.category
                        FoodProviderContract.COLUMN_EVENT_TYPE -> event.type.name
                        FoodProviderContract.COLUMN_EVENT_QUANTITY -> event.quantity
                        FoodProviderContract.COLUMN_EVENT_OCCURRED_AT -> event.occurredAt
                        FoodProviderContract.COLUMN_EVENT_SOURCE -> event.source
                        FoodProviderContract.COLUMN_EVENT_NOTE -> event.note
                        else -> null
                    }
                }.toTypedArray()
            )
        }
        return cursor
    }

    private fun List<ShoppingItem>.toShoppingCursor(projection: Array<out String>?): Cursor {
        val columns = projection ?: FoodProviderContract.DEFAULT_SHOPPING_PROJECTION
        val cursor = MatrixCursor(columns)
        forEach { item ->
            cursor.addRow(
                columns.map { column ->
                    when (column) {
                        FoodProviderContract.COLUMN_SHOPPING_ID -> item.id
                        FoodProviderContract.COLUMN_SHOPPING_NAME -> item.name
                        FoodProviderContract.COLUMN_SHOPPING_CATEGORY -> item.category
                        FoodProviderContract.COLUMN_SHOPPING_QUANTITY -> item.quantity
                        FoodProviderContract.COLUMN_SHOPPING_SOURCE_RECIPE -> item.sourceRecipe
                        FoodProviderContract.COLUMN_SHOPPING_PURCHASED ->
                            if (item.purchased) 1 else 0
                        FoodProviderContract.COLUMN_SHOPPING_PURCHASED_AT -> item.purchasedAt
                        else -> null
                    }
                }.toTypedArray()
            )
        }
        return cursor
    }

    private fun ContentValues.toFood(id: Int) = Food(
        id = id,
        name = getAsString(FoodProviderContract.COLUMN_NAME).orEmpty(),
        type = getAsString(FoodProviderContract.COLUMN_TYPE).orEmpty(),
        count = getAsInteger(FoodProviderContract.COLUMN_COUNT) ?: 0,
        expireDate = getAsString(FoodProviderContract.COLUMN_EXPIRE_DATE).orEmpty()
    )

    companion object {
        private const val FOOD = 1
        private const val FOOD_ID = 2
        private const val EVENTS = 3
        private const val SHOPPING = 4
        private const val SHOPPING_HISTORY = 5
        private const val EXPIRED_SELECTION = "expireDate < ?"
    }
}
