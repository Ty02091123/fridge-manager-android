package com.fridge.fridgeapp

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.databinding.ActivityMainBinding
import com.fridge.fridgeapp.notification.ExpiryReminderScheduler
import com.fridge.fridgeapp.notification.ReminderPreferences
import com.fridge.fridgeapp.ui.FoodAdapter
import com.fridge.fridgeapp.util.ExpiryUtils
import com.fridge.fridgeapp.viewmodel.InventoryUiState
import com.fridge.fridgeapp.viewmodel.FoodViewModel
import com.fridge.fridgeapp.viewmodel.FoodViewModelFactory
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var viewModel: FoodViewModel
    private var allFoods: List<Food> = emptyList()
    private var inventoryStatus = InventoryStatusFilter.ALL
    private var selectedCategory: String? = null
    private val adapter = FoodAdapter(
        onEdit = ::openFoodForm,
        onDelete = ::confirmDelete,
        onQuantityChange = ::changeQuantity
    )
    private val formLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        saveFormResult(result.data ?: return@registerForActivityResult)
    }
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startExpiryCheck()
        } else {
            Snackbar.make(
                binding.root,
                R.string.notification_permission_denied,
                Snackbar.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // 初始化数据库
        val db = AppDatabase.getInstance(this)
        val dao = db.foodDao()
        viewModel = ViewModelProvider(this, FoodViewModelFactory(dao))[FoodViewModel::class.java]

        binding.rvFood.adapter = adapter
        binding.rvFood.layoutManager = LinearLayoutManager(this)

        // Flow 在界面可见时持续收集，避免 Activity 销毁后继续更新列表。
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    when (state) {
                        InventoryUiState.Loading -> renderLoading()
                        is InventoryUiState.Content -> {
                            allFoods = state.foods
                            renderInventorySummary(state.foods)
                            applyInventoryFilters()
                        }
                        is InventoryUiState.Error -> renderError(state.message)
                    }
                }
            }
        }

        binding.btnAdd.setOnClickListener { openFoodForm() }
        binding.btnRetry.setOnClickListener { viewModel.retry() }
        binding.btnCheckNow.setOnClickListener { requestExpiryCheck() }
        binding.btnRecipes.setOnClickListener {
            startActivity(Intent(this, RecipeActivity::class.java))
        }
        binding.btnDashboard.setOnClickListener { openDashboard() }
        setupInventoryFilters()
        binding.toolbar.inflateMenu(R.menu.menu_main)
        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_reminder_settings) {
                startActivity(Intent(this, ReminderSettingsActivity::class.java))
                true
            } else {
                false
            }
        }

        ExpiryReminderScheduler.schedule(this)
        requestNotificationPermissionIfNeeded()
    }

    private fun openFoodForm(food: Food? = null) {
        val intent = Intent(this, FoodFormActivity::class.java)
        food?.let {
            intent.putExtra(FoodFormActivity.EXTRA_ID, it.id)
            intent.putExtra(FoodFormActivity.EXTRA_NAME, it.name)
            intent.putExtra(FoodFormActivity.EXTRA_TYPE, it.type)
            intent.putExtra(FoodFormActivity.EXTRA_COUNT, it.count)
            intent.putExtra(FoodFormActivity.EXTRA_EXPIRE_DATE, it.expireDate)
        }
        formLauncher.launch(intent)
    }

    private fun saveFormResult(data: Intent) {
        val id = data.getIntExtra(FoodFormActivity.EXTRA_ID, 0)
        val food = Food(
            id = id,
            name = data.getStringExtra(FoodFormActivity.EXTRA_NAME).orEmpty(),
            type = data.getStringExtra(FoodFormActivity.EXTRA_TYPE).orEmpty(),
            count = data.getIntExtra(FoodFormActivity.EXTRA_COUNT, 1),
            expireDate = data.getStringExtra(FoodFormActivity.EXTRA_EXPIRE_DATE).orEmpty()
        )
        if (id == 0) {
            viewModel.insertFood(food)
        } else {
            viewModel.updateFood(food)
        }
        Snackbar.make(
            binding.root,
            getString(if (id == 0) R.string.food_added else R.string.food_updated),
            Snackbar.LENGTH_SHORT
        ).show()
    }

    private fun confirmDelete(food: Food) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_food_title)
            .setMessage(getString(R.string.delete_food_message, food.name))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                viewModel.deleteFood(food)
                Snackbar.make(binding.root, R.string.food_deleted, Snackbar.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun changeQuantity(food: Food, delta: Int) {
        when {
            delta < 0 && food.count <= 1 -> confirmConsumed(food)
            delta > 0 && food.count >= MAX_FOOD_COUNT -> {
                Snackbar.make(binding.root, R.string.quantity_limit_reached, Snackbar.LENGTH_SHORT)
                    .show()
            }
            else -> viewModel.adjustFoodCount(food.id, delta)
        }
    }

    private fun confirmConsumed(food: Food) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.food_consumed_title)
            .setMessage(getString(R.string.food_consumed_message, food.name))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.mark_consumed) { _, _ ->
                viewModel.deleteFood(food)
                Snackbar.make(binding.root, R.string.food_consumed_done, Snackbar.LENGTH_LONG)
                    .setAction(R.string.undo) {
                        viewModel.insertFood(food.copy(id = 0))
                    }
                    .show()
            }
            .show()
    }

    private fun renderInventorySummary(foods: List<Food>) {
        binding.progressBar.visibility = android.view.View.GONE
        binding.errorState.visibility = android.view.View.GONE
        binding.rvFood.visibility = android.view.View.VISIBLE
        val expiring = foods.count { ExpiryUtils.isExpiringSoon(it.expireDate) }
        val expired = foods.count { ExpiryUtils.isExpired(it.expireDate) }
        binding.tvSummary.text = getString(
            R.string.inventory_summary,
            foods.size,
            expiring,
            expired
        )
    }

    private fun renderLoading() {
        binding.progressBar.visibility = android.view.View.VISIBLE
        binding.errorState.visibility = android.view.View.GONE
        binding.emptyState.visibility = android.view.View.GONE
        binding.rvFood.visibility = android.view.View.GONE
        binding.tvSummary.setText(R.string.inventory_summary_loading)
    }

    private fun renderError(message: String) {
        allFoods = emptyList()
        binding.progressBar.visibility = android.view.View.GONE
        binding.rvFood.visibility = android.view.View.GONE
        binding.emptyState.visibility = android.view.View.GONE
        binding.errorState.visibility = android.view.View.VISIBLE
        binding.tvErrorMessage.text = message
        binding.tvSummary.setText(R.string.inventory_summary_error)
    }

    private fun setupInventoryFilters() {
        binding.etSearch.doAfterTextChanged { applyInventoryFilters() }
        binding.chipStatusGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            inventoryStatus = when (checkedIds.firstOrNull()) {
                R.id.chip_fresh -> InventoryStatusFilter.FRESH
                R.id.chip_expiring -> InventoryStatusFilter.EXPIRING
                R.id.chip_expired -> InventoryStatusFilter.EXPIRED
                else -> InventoryStatusFilter.ALL
            }
            applyInventoryFilters()
        }

        val categories = listOf(getString(R.string.all_categories)) +
            resources.getStringArray(R.array.food_types).toList()
        binding.actFilterType.setSimpleItems(categories.toTypedArray())
        binding.actFilterType.setText(getString(R.string.all_categories), false)
        binding.actFilterType.setOnItemClickListener { _, _, position, _ ->
            selectedCategory = if (position == 0) null else categories[position]
            applyInventoryFilters()
        }
    }

    private fun applyInventoryFilters() {
        val query = binding.etSearch.text?.toString()?.trim().orEmpty()
        val filtered = allFoods.filter { food ->
            val matchesQuery = query.isBlank() ||
                food.name.contains(query, ignoreCase = true) ||
                food.type.contains(query, ignoreCase = true)
            val matchesCategory = selectedCategory == null || food.type == selectedCategory
            val matchesStatus = when (inventoryStatus) {
                InventoryStatusFilter.ALL -> true
                InventoryStatusFilter.FRESH ->
                    !ExpiryUtils.isExpiringSoon(food.expireDate) &&
                        !ExpiryUtils.isExpired(food.expireDate)
                InventoryStatusFilter.EXPIRING -> ExpiryUtils.isExpiringSoon(food.expireDate)
                InventoryStatusFilter.EXPIRED -> ExpiryUtils.isExpired(food.expireDate)
            }
            matchesQuery && matchesCategory && matchesStatus
        }

        adapter.submitList(filtered)
        val noInventory = allFoods.isEmpty()
        binding.emptyState.visibility =
            if (filtered.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
        binding.rvFood.visibility =
            if (filtered.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        binding.tvEmptyTitle.setText(
            if (noInventory) R.string.empty_inventory_title else R.string.no_filter_results_title
        )
        binding.tvEmptyHint.setText(
            if (noInventory) R.string.empty_inventory_hint else R.string.no_filter_results_hint
        )
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun requestExpiryCheck() {
        if (!ReminderPreferences.load(this).enabled) {
            Snackbar.make(binding.root, R.string.reminder_disabled, Snackbar.LENGTH_SHORT).show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startExpiryCheck()
        }
    }

    private fun startExpiryCheck() {
        ExpiryReminderScheduler.checkNow(this)
        Snackbar.make(binding.root, R.string.check_started, Snackbar.LENGTH_SHORT).show()
    }

    private fun openDashboard() {
        val launchIntent = packageManager.getLaunchIntentForPackage(DASHBOARD_PACKAGE)
        if (launchIntent == null) {
            Snackbar.make(
                binding.root,
                R.string.dashboard_not_installed,
                Snackbar.LENGTH_LONG
            ).show()
            return
        }
        startActivity(launchIntent)
    }

    companion object {
        private const val DASHBOARD_PACKAGE = "com.fridge.dashboard"
        private const val MAX_FOOD_COUNT = 999_999
    }
}

private enum class InventoryStatusFilter {
    ALL,
    FRESH,
    EXPIRING,
    EXPIRED
}
