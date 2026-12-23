package com.fridge.fridgeapp.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.repository.InventoryRepository

class FoodViewModelFactory(private val database: AppDatabase) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(FoodViewModel::class.java)) {
            return FoodViewModel(
                database.foodDao(),
                InventoryRepository(database)
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
