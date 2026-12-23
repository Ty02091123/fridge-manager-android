package com.fridge.dashboard

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.fridge.dashboard.data.AnalyticsCalculator
import com.fridge.dashboard.data.DashboardAiClient
import com.fridge.dashboard.data.DashboardAnalytics
import com.fridge.dashboard.data.DashboardDateUtils
import com.fridge.dashboard.data.DashboardSecureKeyStore
import com.fridge.dashboard.data.FoodDataSource
import com.fridge.dashboard.data.FoodItem
import com.fridge.dashboard.data.InventoryCsvExporter
import com.fridge.dashboard.databinding.ActivityDashboardBinding
import com.fridge.dashboard.databinding.DialogAiKeyBinding
import com.fridge.dashboard.ui.FoodSummaryAdapter
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

class DashboardActivity : AppCompatActivity() {
    private lateinit var binding: ActivityDashboardBinding
    private lateinit var keyStore: DashboardSecureKeyStore
    private val adapter = FoodSummaryAdapter()
    private var currentFoods: List<FoodItem> = emptyList()
    private var currentAnalytics: DashboardAnalytics? = null
    private var periodDays = 7
    private val createCsvLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) writeCsv(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)
        keyStore = DashboardSecureKeyStore(this)

        binding.rvFood.adapter = adapter
        binding.rvFood.layoutManager = LinearLayoutManager(this)
        binding.btnRefresh.setOnClickListener { loadData() }
        binding.btnRetry.setOnClickListener { loadData() }
        binding.btnOpenMain.setOnClickListener { openMainApp() }
        binding.btnExport.setOnClickListener { exportCsv() }
        binding.btnCleanup.setOnClickListener { confirmCleanupExpired() }
        binding.btnGenerateReport.setOnClickListener { generateAiReport() }
        binding.btnAiKey.setOnClickListener { showAiKeyDialog() }
        binding.chipPeriod.setOnCheckedStateChangeListener { _, checkedIds ->
            periodDays = if (checkedIds.firstOrNull() == R.id.chip_period_30) 30 else 7
            loadData()
        }
    }

    override fun onResume() {
        super.onResume()
        loadData()
    }

    private fun loadData() {
        renderLoading()
        lifecycleScope.launch {
            runCatching {
                val foods = FoodDataSource.load(this@DashboardActivity)
                val events = FoodDataSource.loadEvents(this@DashboardActivity)
                val shopping = FoodDataSource.loadShoppingHistory(this@DashboardActivity)
                foods to AnalyticsCalculator.calculate(
                    foods = foods,
                    events = events,
                    shopping = shopping,
                    periodDays = periodDays
                )
            }.onSuccess { (foods, analytics) ->
                currentFoods = foods
                currentAnalytics = analytics
                adapter.submitList(foods)
                renderContent(foods, analytics)
            }.onFailure { renderError(it.localizedMessage.orEmpty()) }
        }
    }

    private fun renderLoading() {
        binding.progressBar.visibility = View.VISIBLE
        binding.errorState.visibility = View.GONE
        binding.tvSummary.setText(R.string.dashboard_loading)
        binding.btnExport.isEnabled = false
        binding.btnCleanup.isEnabled = false
        binding.btnGenerateReport.isEnabled = false
    }

    private fun renderContent(foods: List<FoodItem>, analytics: DashboardAnalytics) {
        binding.progressBar.visibility = View.GONE
        binding.errorState.visibility = View.GONE
        binding.emptyState.visibility = if (foods.isEmpty()) View.VISIBLE else View.GONE
        binding.rvFood.visibility = if (foods.isEmpty()) View.GONE else View.VISIBLE
        binding.btnExport.isEnabled = foods.isNotEmpty()
        binding.btnCleanup.isEnabled = analytics.expiredCount > 0
        binding.btnGenerateReport.isEnabled = true

        binding.healthChart.setData(analytics.healthScore, analytics.healthLevel)
        binding.tvSummary.text = getString(
            R.string.dashboard_summary,
            analytics.totalSpecies,
            analytics.totalUnits,
            analytics.expiringCount,
            analytics.expiredCount
        )
        binding.healthChart.contentDescription =
            "${analytics.healthScore} 分，${analytics.healthLevel}"

        binding.tvKpis.text = buildString {
            appendLine(getString(R.string.kpi_stock_in, analytics.stockIn))
            appendLine(getString(R.string.kpi_consumed, analytics.consumed))
            appendLine(getString(R.string.kpi_waste, analytics.waste))
            append(
                getString(
                    R.string.kpi_waste_rate,
                    (analytics.wasteRate * 100).roundToInt()
                )
            )
        }

        binding.expiryChart.setData(
            analytics.freshCount,
            analytics.expiringCount,
            analytics.expiredCount
        )
        binding.tvFreshCount.text = getString(R.string.chart_fresh, analytics.freshCount)
        binding.tvExpiringCount.text = getString(R.string.chart_expiring, analytics.expiringCount)
        binding.tvExpiredCount.text = getString(R.string.chart_expired, analytics.expiredCount)
        binding.categoryChart.setData(analytics.categoryInventory)
        binding.trendChart.setData(analytics.trend)

        binding.tvWasteSummary.text = when {
            analytics.waste > 0 -> getString(
                R.string.waste_summary_value,
                analytics.waste,
                analytics.topWasteCategory.ifBlank { getString(R.string.category_other) },
                analytics.topWastedFood.ifBlank { getString(R.string.not_available) }
            )
            else -> getString(R.string.waste_summary_empty)
        }
        binding.tvRecipeStats.text = if (analytics.recipeCookCount > 0) {
            getString(
                R.string.recipe_stats_value,
                analytics.recipeCookCount,
                analytics.mostCookedRecipe.ifBlank { getString(R.string.not_available) },
                analytics.shoppingPurchased,
                analytics.shoppingTotal
            )
        } else {
            getString(
                R.string.recipe_stats_empty,
                analytics.shoppingPurchased,
                analytics.shoppingTotal
            )
        }
        binding.tvInsights.text = analytics.insights.joinToString("\n") { "• $it" }
    }

    private fun renderError(message: String) {
        currentFoods = emptyList()
        currentAnalytics = null
        binding.progressBar.visibility = View.GONE
        binding.errorState.visibility = View.VISIBLE
        binding.emptyState.visibility = View.GONE
        binding.btnExport.isEnabled = false
        binding.btnCleanup.isEnabled = false
        binding.btnGenerateReport.isEnabled = false
        binding.tvError.text = message.ifBlank { getString(R.string.dashboard_error_hint) }
        binding.tvSummary.setText(R.string.dashboard_error_summary)
    }

    private fun showAiKeyDialog() {
        val dialogBinding = DialogAiKeyBinding.inflate(layoutInflater)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.ai_key_dialog_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.clear_key) { _, _ ->
                keyStore.save("")
                Snackbar.make(binding.root, R.string.key_cleared, Snackbar.LENGTH_SHORT).show()
            }
            .setPositiveButton(R.string.save_key) { _, _ ->
                val key = dialogBinding.etDashboardApiKey.text?.toString()?.trim().orEmpty()
                keyStore.save(key)
                Snackbar.make(
                    binding.root,
                    if (key.isBlank()) R.string.key_cleared else R.string.key_saved,
                    Snackbar.LENGTH_SHORT
                ).show()
            }.show()
    }

    private fun generateAiReport() {
        val analytics = currentAnalytics ?: return
        val key = keyStore.load()
        if (key.isNullOrBlank()) {
            Snackbar.make(binding.root, R.string.ai_key_missing, Snackbar.LENGTH_LONG)
                .setAction(R.string.configure_key_short) { showAiKeyDialog() }
                .show()
            return
        }
        binding.btnGenerateReport.isEnabled = false
        binding.tvAiReport.setText(R.string.ai_report_loading)
        lifecycleScope.launch {
            runCatching {
                DashboardAiClient.generateWeeklyReport(key, analytics)
            }.onSuccess {
                binding.tvAiReport.text = it
            }.onFailure {
                binding.tvAiReport.text = getString(
                    R.string.ai_report_failed,
                    it.localizedMessage ?: getString(R.string.unknown_error)
                )
            }
            binding.btnGenerateReport.isEnabled = true
        }
    }

    private fun openMainApp() {
        val intent = packageManager.getLaunchIntentForPackage(MAIN_APP_PACKAGE)
        if (intent == null) {
            Snackbar.make(binding.root, R.string.main_app_not_installed, Snackbar.LENGTH_LONG)
                .show()
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        runCatching {
            startActivity(intent)
            finish()
        }.onFailure {
            Snackbar.make(binding.root, R.string.main_app_not_installed, Snackbar.LENGTH_LONG)
                .show()
        }
    }

    private fun exportCsv() {
        if (currentFoods.isEmpty()) {
            Snackbar.make(binding.root, R.string.export_no_data, Snackbar.LENGTH_SHORT).show()
            return
        }
        createCsvLauncher.launch("fridge-inventory-${DashboardDateUtils.todayText()}.csv")
    }

    private fun writeCsv(uri: Uri) {
        lifecycleScope.launch {
            runCatching { InventoryCsvExporter.write(this@DashboardActivity, uri, currentFoods) }
                .onSuccess {
                    Snackbar.make(binding.root, R.string.export_success, Snackbar.LENGTH_LONG).show()
                }
                .onFailure {
                    Snackbar.make(binding.root, R.string.export_failed, Snackbar.LENGTH_LONG).show()
                }
        }
    }

    private fun confirmCleanupExpired() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cleanup_title)
            .setMessage(R.string.cleanup_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.cleanup_confirm) { _, _ -> cleanupExpired() }
            .show()
    }

    private fun cleanupExpired() {
        lifecycleScope.launch {
            runCatching {
                FoodDataSource.deleteExpired(
                    this@DashboardActivity,
                    DashboardDateUtils.todayText()
                )
            }.onSuccess { count ->
                Snackbar.make(
                    binding.root,
                    getString(R.string.cleanup_success, count),
                    Snackbar.LENGTH_SHORT
                ).show()
                loadData()
            }.onFailure {
                Snackbar.make(binding.root, R.string.cleanup_failed, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        private const val MAIN_APP_PACKAGE = "com.fridge.fridgeapp"
    }
}
