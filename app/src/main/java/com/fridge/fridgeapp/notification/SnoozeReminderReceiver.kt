package com.fridge.fridgeapp.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class SnoozeReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        ExpiryReminderScheduler.scheduleSnooze(context.applicationContext)
    }
}
