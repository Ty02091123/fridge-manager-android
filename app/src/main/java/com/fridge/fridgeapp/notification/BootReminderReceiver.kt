package com.fridge.fridgeapp.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED ||
            intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            ExpiryReminderScheduler.schedule(context.applicationContext, forceReschedule = true)
        }
    }
}
