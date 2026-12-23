package com.fridge.fridgeapp

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.fridge.fridgeapp.ai.AiService
import com.fridge.fridgeapp.ai.SecureApiKeyStore
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.database.Food
import com.fridge.fridgeapp.databinding.ActivityReceiptImportBinding
import com.fridge.fridgeapp.repository.InventoryRepository
import com.fridge.fridgeapp.ui.ReceiptItemAdapter
import com.fridge.fridgeapp.ui.SelectableReceiptItem
import com.fridge.fridgeapp.util.ShelfLifePolicy
import com.google.android.material.snackbar.Snackbar
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ReceiptImportActivity : AppCompatActivity() {
    private lateinit var binding: ActivityReceiptImportBinding
    private lateinit var keyStore: SecureApiKeyStore
    private lateinit var repository: InventoryRepository
    private val aiService = AiService()
    private val adapter = ReceiptItemAdapter()
    private val imagePicker = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) processImage(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReceiptImportBinding.inflate(layoutInflater)
        setContentView(binding.root)
        keyStore = SecureApiKeyStore(this)
        repository = InventoryRepository(AppDatabase.getInstance(this))

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.rvItems.layoutManager = LinearLayoutManager(this)
        binding.rvItems.adapter = adapter
        binding.btnPickImage.setOnClickListener { pickImage() }
        binding.btnConfirm.setOnClickListener { confirmImport() }
    }

    private fun pickImage() {
        val key = keyStore.load()
        if (key.isNullOrBlank()) {
            Snackbar.make(binding.root, R.string.ai_key_missing, Snackbar.LENGTH_LONG)
                .setAction(R.string.go_to_settings) {
                    startActivity(Intent(this, AiSettingsActivity::class.java))
                }.show()
            return
        }
        imagePicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    private fun processImage(uri: Uri) {
        val key = keyStore.load() ?: return
        setBusy(true)
        binding.tvStatus.setText(R.string.receipt_ocr_loading)
        lifecycleScope.launch {
            runCatching {
                val bitmap = withContext(Dispatchers.IO) { loadBitmap(uri) }
                val ocrText = recognizeText(bitmap)
                if (ocrText.isBlank()) error(getString(R.string.receipt_ocr_empty))
                binding.tvOcrPreview.text = getString(
                    R.string.receipt_ocr_preview,
                    ocrText.take(1200)
                )
                binding.tvOcrPreview.visibility = View.VISIBLE
                binding.tvStatus.setText(R.string.receipt_ai_loading)
                aiService.parseReceipt(key, ocrText)
            }.onSuccess { parsed ->
                val items = parsed.map {
                    SelectableReceiptItem(it.name, it.category, it.quantity)
                }
                adapter.submitItems(items)
                binding.tvStatus.text = getString(R.string.receipt_result_count, items.size)
                binding.btnConfirm.isEnabled = items.isNotEmpty()
            }.onFailure { error ->
                binding.tvStatus.text = getString(
                    R.string.receipt_failed,
                    error.localizedMessage ?: getString(R.string.unknown_error)
                )
                binding.btnConfirm.isEnabled = false
            }
            setBusy(false)
        }
    }

    private suspend fun recognizeText(bitmap: Bitmap): String =
        suspendCancellableCoroutine { continuation ->
            val recognizer = TextRecognition.getClient(
                ChineseTextRecognizerOptions.Builder().build()
            )
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { result ->
                    recognizer.close()
                    if (continuation.isActive) continuation.resume(result.text)
                }
                .addOnFailureListener { error ->
                    recognizer.close()
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
        }

    private fun loadBitmap(uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        var sample = 1
        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error(getString(R.string.receipt_image_failed))
    }

    private fun confirmImport() {
        val items = adapter.selectedItems()
        if (items.isEmpty()) {
            Snackbar.make(binding.root, R.string.receipt_select_one, Snackbar.LENGTH_SHORT).show()
            return
        }
        binding.btnConfirm.isEnabled = false
        lifecycleScope.launch {
            runCatching {
                items.forEach { item ->
                    repository.addFood(
                        Food(
                            name = item.name,
                            type = item.category,
                            count = item.quantity,
                            expireDate = ShelfLifePolicy.expiryDate(item.category)
                        ),
                        source = "小票识别入库"
                    )
                }
            }.onSuccess {
                Snackbar.make(
                    binding.root,
                    getString(R.string.receipt_import_success, items.size),
                    Snackbar.LENGTH_LONG
                ).show()
                adapter.submitItems(emptyList())
                binding.tvStatus.setText(R.string.receipt_import_done)
            }.onFailure {
                binding.btnConfirm.isEnabled = true
                Snackbar.make(binding.root, R.string.receipt_import_failed, Snackbar.LENGTH_LONG)
                    .show()
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        binding.progressBar.visibility = if (busy) View.VISIBLE else View.GONE
        binding.btnPickImage.isEnabled = !busy
        if (busy) binding.btnConfirm.isEnabled = false
    }
}
