package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.BuildConfig
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesStore
import com.example.telemetry.AppTelemetry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Restores all AlarmManager reminders automatically after:
 * 1. Seamless in-place APK update (ACTION_MY_PACKAGE_REPLACED), because Android cancels app alarms on package replacement.
 * 2. Device reboot (ACTION_BOOT_COMPLETED), because AlarmManager alarms do not survive power-off.
 */
class PackageUpdateAndBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_MY_PACKAGE_REPLACED && action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                handleReschedule(context.applicationContext, action)
            } catch (err: Throwable) {
                AppTelemetry.logError(
                    groupId = "package_update_boot_receiver",
                    message = "Failed to restore alarms on $action",
                    throwable = err
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        internal suspend fun handleReschedule(
            context: Context,
            action: String,
            dbOverride: AppDatabase? = null,
            prefsOverride: PreferencesStore? = null
        ) {
            val db = dbOverride ?: AppDatabase.getInstance(context)
            val prefsStore = prefsOverride ?: PreferencesStore(context)
            val cards = db.creditCardDao().getAllCardsOnce()
            val deposits = db.depositDao().getActiveDepositsOnce()
            val movementsByDepositId = db.savingsMovementDao().getAllMovementsOnce().groupBy { it.depositId }
            val prefs = prefsStore.preferencesFlow.first()

            KeyDateAlarmScheduler.rescheduleAll(
                context = context,
                cards = cards,
                deposits = deposits,
                creditEnabled = prefs.creditRemindersEnabled,
                depositEnabled = prefs.depositRemindersEnabled,
                movementsByDepositId = movementsByDepositId
            )

            val eventName = if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                "app_updated_in_place"
            } else {
                "device_boot_rescheduled"
            }
            AppTelemetry.logEvent(
                name = eventName,
                params = mapOf(
                    "version_name" to BuildConfig.VERSION_NAME,
                    "version_code" to BuildConfig.VERSION_CODE,
                    "cards_count" to cards.size,
                    "active_deposits_count" to deposits.size,
                    "credit_reminders_enabled" to prefs.creditRemindersEnabled,
                    "deposit_reminders_enabled" to prefs.depositRemindersEnabled
                ),
                flushImmediately = true
            )
        }
    }
}
