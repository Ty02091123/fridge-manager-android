package com.fridge.fridgeapp

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.fridge.fridgeapp.ai.SecureApiKeyStore
import com.fridge.fridgeapp.databinding.ActivityAiSettingsBinding
import com.google.android.material.snackbar.Snackbar

class AiSettingsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityAiSettingsBinding
    private lateinit var keyStore: SecureApiKeyStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAiSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        keyStore = SecureApiKeyStore(this)
        binding.toolbar.setNavigationOnClickListener { finish() }
        keyStore.load()?.takeIf(String::isNotBlank)?.let {
            binding.etApiKey.setText(it)
        }
        updateStatus()
        binding.btnSaveKey.setOnClickListener {
            val key = binding.etApiKey.text?.toString()?.trim().orEmpty()
            if (key.isBlank()) {
                binding.tilApiKey.error = getString(R.string.ai_key_required)
            } else {
                binding.tilApiKey.error = null
                keyStore.save(key)
                binding.etApiKey.setText("")
                updateStatus()
                Snackbar.make(binding.root, R.string.ai_key_saved, Snackbar.LENGTH_SHORT).show()
            }
        }
        binding.btnClearKey.setOnClickListener {
            keyStore.save("")
            binding.etApiKey.setText("")
            updateStatus()
            Snackbar.make(binding.root, R.string.ai_key_cleared, Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun updateStatus() {
        binding.tvKeyStatus.setText(
            if (keyStore.hasKey()) R.string.ai_key_configured else R.string.ai_key_not_configured
        )
        binding.btnClearKey.isEnabled = keyStore.hasKey()
    }
}
