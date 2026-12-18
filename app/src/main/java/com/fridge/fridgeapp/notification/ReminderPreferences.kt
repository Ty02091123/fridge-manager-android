package com.fridge.fridgeapp.notification

import android.content.Context

data class ReminderSettings(
    val enabled: Boolean = true,
    val daysBefore: Int = 7,
    val hour: Int = 9,
    val minute: Int = 0
)

object ReminderPreferences {
    private const val PREFS_NAME = "expiry_reminder_settings"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DAYS_BEFORE = "days_before"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"

    fun load(context: Context): ReminderSettings {
        val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return ReminderSettings(
            enabled = preferences.getBoolean(KEY_ENABLED, true),
            daysBefore = preferences.getInt(KEY_DAYS_BEFORE, 7).coerceIn(1, 7),
            hour = preferences.getInt(KEY_HOUR, 9).coerceIn(0, 23),
            minute = preferences.getInt(KEY_MINUTE, 0).coerceIn(0, 59)
        )
    }

    fun save(context: Context, settings: ReminderSettings) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, settings.enabled)
            .putInt(KEY_DAYS_BEFORE, settings.daysBefore.coerceIn(1, 7))
            .putInt(KEY_HOUR, settings.hour.coerceIn(0, 23))
            .putInt(KEY_MINUTE, settings.minute.coerceIn(0, 59))
            .apply()
    }
}
