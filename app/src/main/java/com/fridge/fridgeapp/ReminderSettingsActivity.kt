package com.fridge.fridgeapp

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.fridge.fridgeapp.databinding.ActivityReminderSettingsBinding
import com.fridge.fridgeapp.notification.ExpiryReminderScheduler
import com.fridge.fridgeapp.notification.ReminderPreferences
import com.fridge.fridgeapp.notification.ReminderSettings
import com.google.android.material.snackbar.Snackbar
import java.util.Locale

class ReminderSettingsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityReminderSettingsBinding
    private lateinit var settings: ReminderSettings
    private var testAfterPermission = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        updatePermissionStatus()
        if (granted && testAfterPermission) {
            startTestNotification()
        } else if (!granted) {
            Snackbar.make(binding.root, R.string.permission_denied_settings, Snackbar.LENGTH_LONG)
                .show()
        }
        testAfterPermission = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReminderSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        settings = ReminderPreferences.load(this)

        binding.toolbar.setNavigationOnClickListener { finish() }
        populateForm()
        setupActions()
        updatePermissionStatus()
    }

    private fun populateForm() {
        binding.switchReminderEnabled.isChecked = settings.enabled
        val selectedDay = settings.leadDays.maxOrNull() ?: settings.daysBefore
        binding.chipLeadDays.check(
            when (selectedDay) {
                1 -> R.id.chip_day_1
                3 -> R.id.chip_day_3
                else -> R.id.chip_day_7
            }
        )
        updateDaysLabel(selectedDay)
        updateTimeButton(settings.hour, settings.minute)
    }

    private fun setupActions() {
        binding.chipLeadDays.setOnCheckedStateChangeListener { _, checkedIds ->
            updateDaysLabel(
                when (checkedIds.firstOrNull()) {
                    R.id.chip_day_1 -> 1
                    R.id.chip_day_3 -> 3
                    else -> 7
                }
            )
        }
        binding.btnPickTime.setOnClickListener { showTimePicker() }
        binding.btnRequestPermission.setOnClickListener { requestNotificationPermission() }
        binding.btnSaveReminder.setOnClickListener {
            saveAndReschedule()
        }
        binding.btnTestNotification.setOnClickListener {
            saveAndReschedule(showMessage = false)
            startTestNotification()
        }
    }

    private fun updateDaysLabel(days: Int) {
        binding.tvDaysValue.text = getString(R.string.reminder_days_value, days)
    }

    private fun updateTimeButton(hour: Int, minute: Int) {
        binding.btnPickTime.text = String.format(Locale.CHINA, "%02d:%02d", hour, minute)
        settings = settings.copy(hour = hour, minute = minute)
    }

    private fun showTimePicker() {
        TimePickerDialog(
            this,
            { _, hour, minute ->
                updateTimeButton(hour, minute)
            },
            settings.hour,
            settings.minute,
            true
        ).show()
    }

    private fun currentSettings(): ReminderSettings = settings.copy(
        enabled = binding.switchReminderEnabled.isChecked,
        daysBefore = when (binding.chipLeadDays.checkedChipId) {
            R.id.chip_day_1 -> 1
            R.id.chip_day_3 -> 3
            else -> 7
        },
        leadDays = setOf(
            when (binding.chipLeadDays.checkedChipId) {
                R.id.chip_day_1 -> 1
                R.id.chip_day_3 -> 3
                else -> 7
            }
        )
    )

    private fun saveAndReschedule(showMessage: Boolean = true) {
        settings = currentSettings()
        ReminderPreferences.save(this, settings)
        ExpiryReminderScheduler.schedule(this, forceReschedule = true)
        if (showMessage) {
            Snackbar.make(binding.root, R.string.reminder_saved, Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun startTestNotification() {
        if (!binding.switchReminderEnabled.isChecked) {
            Snackbar.make(binding.root, R.string.reminder_disabled, Snackbar.LENGTH_SHORT).show()
            return
        }
        if (needsNotificationPermission()) {
            testAfterPermission = true
            requestNotificationPermission()
            return
        }
        ExpiryReminderScheduler.checkNow(this)
        Snackbar.make(binding.root, R.string.test_notification_started, Snackbar.LENGTH_SHORT)
            .show()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun needsNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED

    private fun updatePermissionStatus() {
        when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> {
                binding.tvPermissionStatus.setText(R.string.permission_not_required)
                binding.btnRequestPermission.visibility = android.view.View.GONE
            }
            needsNotificationPermission() -> {
                binding.tvPermissionStatus.setText(R.string.permission_not_granted)
                binding.btnRequestPermission.visibility = android.view.View.VISIBLE
            }
            else -> {
                binding.tvPermissionStatus.setText(R.string.permission_granted)
                binding.btnRequestPermission.visibility = android.view.View.GONE
            }
        }
    }
}
