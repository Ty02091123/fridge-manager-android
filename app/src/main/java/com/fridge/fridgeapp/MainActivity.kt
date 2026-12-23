package com.fridge.fridgeapp

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.databinding.ActivityMainBinding
import com.fridge.fridgeapp.notification.ExpiryReminderScheduler
import com.fridge.fridgeapp.notification.ReminderPreferences
import com.fridge.fridgeapp.repository.InventoryRepository
import com.fridge.fridgeapp.ui.FoodAdapter
import com.fridge.fridgeapp.util.ExpiryUtils
import com.fridge.fridgeapp.viewmodel.FoodViewModel
import com.fridge.fridgeapp.viewmodel.FoodViewModelFactory
import com.fridge.fridgeapp.viewmodel.InventoryUiState
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var viewModel: FoodViewModel
    private lateinit var database: AppDatabase
    private lateinit var repository: InventoryRepository
    private var allFoods: List<Food> = emptyList()
    private var inventoryStatus = InventoryStatusFilter.ALL
    private var selectedCategory: String? = null
    private var sortMode = SortMode.EXPIRY
    private val selectedIds = mutableSetOf<Int>()
    private val adapter = FoodAdapter(
        onEdit = { openFoodForm(it) },
        onDelete = ::confirmRemoveOrDiscard,
        onQuantityChange = ::changeQuantity,
        onSelectionToggle = ::toggleSelection
    )

    private val formLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            saveFormResult(result.data!!)
        }
    }
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startExpiryCheck() else Snackbar.make(
            binding.root,
            R.string.notification_permission_denied,
            Snackbar.LENGTH_LONG
        ).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        database = AppDatabase.getInstance(this)
        repository = InventoryRepository(database)
        viewModel = ViewModelProvider(this, FoodViewModelFactory(database))[FoodViewModel::class.java]

        binding.rvFood.adapter = adapter
        binding.rvFood.layoutManager = LinearLayoutManager(this)
        collectInventory()
        setupActions()
        setupInventoryFilters()
        binding.toolbar.inflateMenu(R.menu.menu_main)
        binding.toolbar.setOnMenuItemClickListener(::handleMenuItem)
        ExpiryReminderScheduler.schedule(this)
        requestNotificationPermissionIfNeeded()
    }

    private fun collectInventory() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    when (state) {
                        InventoryUiState.Loading -> renderLoading()
                        is InventoryUiState.Content -> {
                            allFoods = state.foods
                            selectedIds.retainAll(state.foods.map { it.id }.toSet())
                            renderInventorySummary(state.foods)
                            applyInventoryFilters()
                        }
                        is InventoryUiState.Error -> renderError(state.message)
                    }
                }
            }
        }
    }

    private fun setupActions() {
        binding.btnAdd.setOnClickListener { openFoodForm() }
        binding.btnRetry.setOnClickListener { viewModel.retry() }
        binding.btnCheckNow.setOnClickListener { requestExpiryCheck() }
        binding.btnRecipes.setOnClickListener {
            startActivity(Intent(this, RecipeActivity::class.java))
        }
        binding.btnAiAssistant.setOnClickListener {
            startActivity(Intent(this, AiAssistantActivity::class.java))
        }
        binding.btnReceiptImport.setOnClickListener {
            startActivity(Intent(this, ReceiptImportActivity::class.java))
        }
        binding.btnDashboard.setOnClickListener { openDashboard() }
        binding.btnSortMode.setOnClickListener {
            sortMode = when (sortMode) {
                SortMode.EXPIRY -> SortMode.COUNT_DESC
                SortMode.COUNT_DESC -> SortMode.NAME
                SortMode.NAME -> SortMode.EXPIRY
            }
            binding.btnSortMode.setText(
                when (sortMode) {
                    SortMode.EXPIRY -> R.string.sort_expiry
                    SortMode.COUNT_DESC -> R.string.sort_count
                    SortMode.NAME -> R.string.sort_name
                }
            )
            applyInventoryFilters()
        }
        binding.btnBatchCancel.setOnClickListener { clearSelection() }
        binding.btnBatchDelete.setOnClickListener { batchRemove(discard = false) }
        binding.btnBatchDiscard.setOnClickListener { batchRemove(discard = true) }
    }

    private fun handleMenuItem(item: android.view.MenuItem): Boolean {
        val intent = when (item.itemId) {
            R.id.action_reminder_settings -> Intent(this, ReminderSettingsActivity::class.java)
            R.id.action_ai_assistant -> Intent(this, AiAssistantActivity::class.java)
            R.id.action_ai_settings -> Intent(this, AiSettingsActivity::class.java)
            R.id.action_shopping_list -> Intent(this, ShoppingListActivity::class.java)
            R.id.action_receipt_import -> Intent(this, ReceiptImportActivity::class.java)
            R.id.action_data_tools -> Intent(this, DataToolsActivity::class.java)
            else -> null
        }
        if (intent != null) startActivity(intent)
        return intent != null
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
            val previous = allFoods.firstOrNull { it.id == id }
            if (previous != null) viewModel.updateFood(previous, food)
            else viewModel.insertFood(food)
        }
        Snackbar.make(
            binding.root,
            getString(if (id == 0) R.string.food_added else R.string.food_updated),
            Snackbar.LENGTH_SHORT
        ).show()
    }

    private fun confirmRemoveOrDiscard(food: Food) {
        val expired = ExpiryUtils.isExpired(food.expireDate)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.food_remove_title)
            .setMessage(getString(R.string.food_remove_message, food.name))
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.remove_without_record) { _, _ ->
                lifecycleScope.launch {
                    repository.deleteWithoutEvent(food)
                    offerUndo(food, R.string.food_removed)
                }
            }
            .setPositiveButton(R.string.discard_and_record) { _, _ ->
                lifecycleScope.launch {
                    repository.discard(food, expired, "手动丢弃")
                    offerUndo(
                        food,
                        if (expired) R.string.expired_discarded
                        else R.string.food_discarded
                    )
                }
            }.show()
    }

    private fun offerUndo(food: Food, message: Int) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG)
            .setAction(R.string.undo) {
                viewModel.restoreFood(food)
            }.show()
    }

    private fun changeQuantity(food: Food, delta: Int) {
        when {
            delta < 0 && food.count <= 1 -> confirmConsumed(food)
            delta > 0 && food.count >= MAX_FOOD_COUNT ->
                Snackbar.make(binding.root, R.string.quantity_limit_reached, Snackbar.LENGTH_SHORT)
                    .show()
            else -> viewModel.adjustFoodCount(food.id, delta)
        }
    }

    private fun confirmConsumed(food: Food) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.food_consumed_title)
            .setMessage(getString(R.string.food_consumed_message, food.name))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.mark_consumed) { _, _ ->
                lifecycleScope.launch {
                    repository.consumeLast(food)
                    offerUndo(food, R.string.food_consumed_done)
                }
            }.show()
    }

    private fun renderInventorySummary(foods: List<Food>) {
        binding.progressBar.visibility = View.GONE
        binding.errorState.visibility = View.GONE
        binding.rvFood.visibility = View.VISIBLE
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
        binding.progressBar.visibility = View.VISIBLE
        binding.errorState.visibility = View.GONE
        binding.emptyState.visibility = View.GONE
        binding.rvFood.visibility = View.GONE
        binding.tvSummary.setText(R.string.inventory_summary_loading)
    }

    private fun renderError(message: String) {
        allFoods = emptyList()
        binding.progressBar.visibility = View.GONE
        binding.rvFood.visibility = View.GONE
        binding.emptyState.visibility = View.GONE
        binding.errorState.visibility = View.VISIBLE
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
        }.let { list ->
            when (sortMode) {
                SortMode.EXPIRY -> list.sortedBy { it.expireDate }
                SortMode.COUNT_DESC -> list.sortedByDescending { it.count }
                SortMode.NAME -> list.sortedBy { it.name }
            }
        }
        adapter.submitList(filtered)
        adapter.updateSelection(selectedIds.isNotEmpty(), selectedIds)
        updateSelectionBar()
        val noInventory = allFoods.isEmpty()
        binding.emptyState.visibility =
            if (filtered.isEmpty()) View.VISIBLE else View.GONE
        binding.rvFood.visibility =
            if (filtered.isEmpty()) View.GONE else View.VISIBLE
        binding.tvEmptyTitle.setText(
            if (noInventory) R.string.empty_inventory_title else R.string.no_filter_results_title
        )
        binding.tvEmptyHint.setText(
            if (noInventory) R.string.empty_inventory_hint else R.string.no_filter_results_hint
        )
    }

    private fun toggleSelection(food: Food) {
        if (food.id in selectedIds) selectedIds.remove(food.id) else selectedIds.add(food.id)
        adapter.updateSelection(selectedIds.isNotEmpty(), selectedIds)
        updateSelectionBar()
    }

    private fun updateSelectionBar() {
        val active = selectedIds.isNotEmpty()
        binding.selectionBar.visibility = if (active) View.VISIBLE else View.GONE
        binding.tvSelectionCount.text = getString(R.string.selection_count, selectedIds.size)
    }

    private fun clearSelection() {
        selectedIds.clear()
        adapter.updateSelection(false, emptySet())
        updateSelectionBar()
    }

    private fun batchRemove(discard: Boolean) {
        val foods = allFoods.filter { it.id in selectedIds }
        if (foods.isEmpty()) return
        MaterialAlertDialogBuilder(this)
            .setTitle(
                if (discard) R.string.batch_discard_title else R.string.batch_delete_title
            )
            .setMessage(
                getString(
                    if (discard) R.string.batch_discard_message else R.string.batch_delete_message,
                    foods.size
                )
            )
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.confirm) { _, _ ->
                lifecycleScope.launch {
                    foods.forEach { food ->
                        if (discard) {
                            repository.discard(food, ExpiryUtils.isExpired(food.expireDate), "批量丢弃")
                        } else {
                            repository.deleteWithoutEvent(food)
                        }
                    }
                    clearSelection()
                    Snackbar.make(
                        binding.root,
                        getString(
                            if (discard) R.string.batch_discarded else R.string.batch_deleted,
                            foods.size
                        ),
                        Snackbar.LENGTH_LONG
                    ).setAction(R.string.undo) {
                        lifecycleScope.launch {
                            foods.forEach { repository.restoreFood(it, "批量撤销") }
                        }
                    }.show()
                }
            }.show()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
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
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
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
            Snackbar.make(binding.root, R.string.dashboard_not_installed, Snackbar.LENGTH_LONG)
                .show()
            return
        }
        startActivity(launchIntent)
    }

    companion object {
        private const val DASHBOARD_PACKAGE = "com.fridge.dashboard"
        private const val MAX_FOOD_COUNT = 999_999
    }
}

private enum class InventoryStatusFilter { ALL, FRESH, EXPIRING, EXPIRED }
private enum class SortMode { EXPIRY, COUNT_DESC, NAME }
