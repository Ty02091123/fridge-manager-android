package com.fridge.fridgeapp

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.databinding.ActivityShoppingListBinding
import com.fridge.fridgeapp.repository.InventoryRepository
import com.fridge.fridgeapp.ui.ShoppingAdapter
import com.fridge.fridgeapp.util.ShelfLifePolicy
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class ShoppingListActivity : AppCompatActivity() {
    private lateinit var binding: ActivityShoppingListBinding
    private lateinit var database: AppDatabase
    private lateinit var repository: InventoryRepository
    private val adapter = ShoppingAdapter(::purchase, ::deleteItem)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityShoppingListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        database = AppDatabase.getInstance(this)
        repository = InventoryRepository(database)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.rvShopping.layoutManager = LinearLayoutManager(this)
        binding.rvShopping.adapter = adapter
        setupCategory()
        binding.btnAddShopping.setOnClickListener { addManualItem() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                database.shoppingDao().observeActive().collect { items ->
                    adapter.submitList(items)
                    binding.emptyState.visibility =
                        if (items.isEmpty()) View.VISIBLE else View.GONE
                    binding.rvShopping.visibility =
                        if (items.isEmpty()) View.GONE else View.VISIBLE
                }
            }
        }
    }

    private fun setupCategory() {
        val types = resources.getStringArray(R.array.food_types)
        binding.actCategory.setSimpleItems(types)
        binding.actCategory.setText(getString(R.string.food_type_vegetable), false)
        binding.actCategory.setOnItemClickListener { _, _, position, _ ->
            binding.tvDefaultExpiry.text = getString(
                R.string.default_expiry_hint,
                ShelfLifePolicy.defaultDays(types[position])
            )
        }
        binding.tvDefaultExpiry.text = getString(
            R.string.default_expiry_hint,
            ShelfLifePolicy.defaultDays(getString(R.string.food_type_vegetable))
        )
    }

    private fun addManualItem() {
        val name = binding.etShoppingName.text?.toString()?.trim().orEmpty()
        val category = binding.actCategory.text?.toString()?.trim().orEmpty()
        val quantity = binding.etShoppingCount.text?.toString()?.toIntOrNull()
        var valid = true
        if (name.isBlank()) {
            binding.tilShoppingName.error = getString(R.string.error_food_name)
            valid = false
        } else {
            binding.tilShoppingName.error = null
        }
        if (quantity == null || quantity <= 0) {
            binding.tilShoppingCount.error = getString(R.string.error_food_count)
            valid = false
        } else {
            binding.tilShoppingCount.error = null
        }
        if (!valid || category.isBlank()) return
        lifecycleScope.launch {
            repository.addShoppingItem(name, category, quantity!!)
            binding.etShoppingName.setText("")
            binding.etShoppingCount.setText("1")
            Snackbar.make(binding.root, R.string.shopping_added, Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun purchase(item: com.fridge.fridgeapp.database.ShoppingItem) {
        lifecycleScope.launch {
            val food = repository.purchaseShoppingItem(item.id)
            if (food != null) {
                Snackbar.make(
                    binding.root,
                    getString(R.string.shopping_purchased, food.name, food.expireDate),
                    Snackbar.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun deleteItem(item: com.fridge.fridgeapp.database.ShoppingItem) {
        lifecycleScope.launch {
            repository.removeShoppingItem(item)
            Snackbar.make(binding.root, R.string.shopping_deleted, Snackbar.LENGTH_SHORT).show()
        }
    }
}
