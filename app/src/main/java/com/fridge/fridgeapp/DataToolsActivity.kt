package com.fridge.fridgeapp

import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.fridge.fridgeapp.backup.BackupManager
import com.fridge.fridgeapp.backup.RestoreMode
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.databinding.ActivityDataToolsBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DataToolsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityDataToolsBinding
    private lateinit var database: AppDatabase
    private var pendingImportText: String? = null

    private val createJson = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) exportJson(uri) }
    private val createCsv = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) exportCsv(uri) }
    private val openJson = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) readImport(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDataToolsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        database = AppDatabase.getInstance(this)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnExportJson.setOnClickListener {
            createJson.launch("fridge-backup-${com.fridge.fridgeapp.util.ExpiryUtils.todayText()}.json")
        }
        binding.btnImportJson.setOnClickListener {
            openJson.launch(arrayOf("application/json", "text/plain", "*/*"))
        }
        binding.btnExportCsv.setOnClickListener {
            createCsv.launch("fridge-inventory-${com.fridge.fridgeapp.util.ExpiryUtils.todayText()}.csv")
        }
    }

    private fun exportJson(uri: Uri) {
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val json = BackupManager.exportJson(database)
                    contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)
                        ?.use { it.write(json) } ?: error("无法创建文件")
                }
            }.onSuccess {
                Snackbar.make(binding.root, R.string.backup_export_success, Snackbar.LENGTH_LONG).show()
            }.onFailure {
                Snackbar.make(binding.root, R.string.backup_export_failed, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    private fun exportCsv(uri: Uri) {
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val foods = database.foodDao().getAllFoodOnce()
                    val csv = BackupManager.buildCsv(foods)
                    contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)
                        ?.use { it.write(csv) } ?: error("无法创建文件")
                }
            }.onSuccess {
                Snackbar.make(binding.root, R.string.csv_export_success, Snackbar.LENGTH_LONG).show()
            }.onFailure {
                Snackbar.make(binding.root, R.string.backup_export_failed, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    private fun readImport(uri: Uri) {
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() } ?: error("无法读取文件")
                }
            }.onSuccess { text ->
                if (!text.trimStart().startsWith("{")) {
                    Snackbar.make(binding.root, R.string.backup_invalid_file, Snackbar.LENGTH_LONG)
                        .show()
                } else {
                    pendingImportText = text
                    showRestoreChoices()
                }
            }.onFailure {
                Snackbar.make(binding.root, R.string.backup_read_failed, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    private fun showRestoreChoices() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.restore_mode_title)
            .setMessage(R.string.restore_mode_message)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.restore_merge) { _, _ ->
                restore(RestoreMode.MERGE)
            }
            .setPositiveButton(R.string.restore_overwrite) { _, _ ->
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.restore_overwrite_title)
                    .setMessage(R.string.restore_overwrite_message)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.confirm_overwrite) { _, _ ->
                        restore(RestoreMode.OVERWRITE)
                    }.show()
            }.show()
    }

    private fun restore(mode: RestoreMode) {
        val text = pendingImportText ?: return
        binding.btnImportJson.isEnabled = false
        lifecycleScope.launch {
            runCatching {
                BackupManager.importJson(database, text, mode)
            }.onSuccess { result ->
                pendingImportText = null
                Snackbar.make(
                    binding.root,
                    getString(
                        R.string.restore_success,
                        result.foodsAdded,
                        result.foodsMerged,
                        result.recipesAdded,
                        result.eventsAdded
                    ),
                    Snackbar.LENGTH_LONG
                ).show()
            }.onFailure {
                Snackbar.make(binding.root, R.string.restore_failed, Snackbar.LENGTH_LONG).show()
            }
            binding.btnImportJson.isEnabled = true
        }
    }
}
