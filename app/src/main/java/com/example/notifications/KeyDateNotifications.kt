package com.example.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.CreditCardEntity
import com.example.data.local.DepositEntity
import com.example.data.local.SavingsMovementEntity
import com.example.domain.CalendarDate
import com.example.domain.DepositCalculator
import com.example.domain.DepositProductType
import com.example.domain.GracePeriodCalculator
import com.example.domain.MoneyFormatter
import com.example.telemetry.AppTelemetry

object NotificationHelper {
    const val CHANNEL_CREDIT = "channel_credit_reminders"
    const val CHANNEL_DEPOSIT = "channel_deposit_reminders"

    const val EXTRA_TITLE = "extra_notif_title"
    const val EXTRA_BODY = "extra_notif_body"
    const val EXTRA_CHANNEL = "extra_notif_channel"
    const val EXTRA_NOTIF_ID = "extra_notif_id"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val creditChannel = NotificationChannel(
                CHANNEL_CREDIT,
                context.getString(R.string.notif_channel_credit_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notif_channel_credit_desc)
            }
            val depositChannel = NotificationChannel(
                CHANNEL_DEPOSIT,
                context.getString(R.string.notif_channel_deposit_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notif_channel_deposit_desc)
            }
            manager.createNotificationChannel(creditChannel)
            manager.createNotificationChannel(depositChannel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        body: String
    ): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) {
            AppTelemetry.logEvent(
                name = "notification_blocked_permission",
                params = mapOf("channel" to channelId, "notif_id" to notificationId, "title" to title)
            )
            return false
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            AppTelemetry.logEvent(
                name = "notification_shown",
                params = mapOf("channel" to channelId, "notif_id" to notificationId, "title" to title)
            )
            true
        } catch (err: SecurityException) {
            AppTelemetry.logError("notification_show", "SecurityException posting notification", err)
            false
        }
    }
}

class KeyDateReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(NotificationHelper.EXTRA_TITLE) ?: return
        val body = intent.getStringExtra(NotificationHelper.EXTRA_BODY) ?: return
        val channel = intent.getStringExtra(NotificationHelper.EXTRA_CHANNEL)
            ?: NotificationHelper.CHANNEL_CREDIT
        val notifId = intent.getIntExtra(NotificationHelper.EXTRA_NOTIF_ID, 1001)
        AppTelemetry.logEvent(
            name = "alarm_fired",
            params = mapOf("channel" to channel, "notif_id" to notifId, "title" to title, "body" to body),
            flushImmediately = true
        )
        NotificationHelper.showNotification(context, channel, notifId, title, body)
    }
}

object KeyDateAlarmScheduler {

    private const val PREFS_NAME = "finnace_alarm_registry"
    private const val KEY_ACTIVE_CODES = "active_request_codes"

    fun rescheduleAll(
        context: Context,
        cards: List<CreditCardEntity>,
        deposits: List<DepositEntity>,
        creditEnabled: Boolean,
        depositEnabled: Boolean,
        today: CalendarDate = CalendarDate.today(),
        nowMillis: Long = System.currentTimeMillis(),
        movementsByDepositId: Map<Long, List<SavingsMovementEntity>> = emptyMap()
    ) {
        NotificationHelper.ensureChannels(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // 1. Cancel all previously registered alarms so stale/deleted/disabled items never fire
        val previousCodes = prefs.getStringSet(KEY_ACTIVE_CODES, emptySet()).orEmpty()
        for (rawCode in previousCodes) {
            val code = rawCode.toIntOrNull() ?: continue
            cancelSingle(context, alarmManager, code)
        }

        val scheduledCodes = mutableSetOf<String>()
        var creditAlarms = 0
        var depositAlarms = 0

        if (creditEnabled) {
            for (card in cards) {
                if (!card.remindersEnabled || card.currentDebtKopecks <= 0L) continue
                val status = GracePeriodCalculator.calculateCardStatus(card, today)

                status.graceEndDate?.let { graceEnd ->
                    listOf(3, 1, 0).forEachIndexed { idx, offset ->
                        val triggerDate = graceEnd.plusDays(-offset)
                        val triggerMillis = triggerDate.toLocalMillisAtHour(10, 0)
                        if (triggerMillis > nowMillis) {
                            val prefix = when (offset) {
                                0 -> "Сегодня последний день грейса"
                                1 -> "Завтра заканчивается грейс"
                                else -> "Через $offset дн. заканчивается грейс"
                            }
                            val reqCode = (20000 + card.id * 10 + idx).toInt()
                            scheduleSingle(
                                context = context,
                                alarmManager = alarmManager,
                                requestCode = reqCode,
                                triggerMillis = triggerMillis,
                                channelId = NotificationHelper.CHANNEL_CREDIT,
                                title = "${card.bankName}: ${card.cardName}",
                                body = "$prefix. К погашению без процентов: ${MoneyFormatter.formatKopecks(card.currentDebtKopecks)}."
                            )
                            scheduledCodes.add(reqCode.toString())
                            creditAlarms++
                        }
                    }
                }

                status.nextMinPaymentDate?.let { minDate ->
                    listOf(3, 1).forEachIndexed { idx, offset ->
                        val triggerDate = minDate.plusDays(-offset)
                        val triggerMillis = triggerDate.toLocalMillisAtHour(10, 30)
                        if (triggerMillis > nowMillis) {
                            val prefix = if (offset == 1) "Завтра минимальный платёж" else "Через $offset дн. минимальный платёж"
                            val reqCode = (30000 + card.id * 10 + idx).toInt()
                            scheduleSingle(
                                context = context,
                                alarmManager = alarmManager,
                                requestCode = reqCode,
                                triggerMillis = triggerMillis,
                                channelId = NotificationHelper.CHANNEL_CREDIT,
                                title = "${card.bankName}: ${card.cardName}",
                                body = "$prefix — ${MoneyFormatter.formatKopecks(status.minPaymentAmountKopecks)}."
                            )
                            scheduledCodes.add(reqCode.toString())
                            creditAlarms++
                        }
                    }
                }
            }
        }

        if (depositEnabled) {
            for (deposit in deposits) {
                if (deposit.isClosed) continue
                val productType = DepositProductType.fromKey(deposit.productType)
                val offsets = buildList {
                    if (deposit.notify7Days) add(7)
                    if (deposit.notify3Days) add(3)
                    if (deposit.notify1Day) add(1)
                    if (deposit.notifyOnDay) add(0)
                }

                if (productType == DepositProductType.DEPOSIT) {
                    val endDate = CalendarDate.fromEpochDay(deposit.endEpochDay)
                    offsets.forEachIndexed { idx, offset ->
                        val triggerDate = endDate.plusDays(-offset)
                        val triggerMillis = triggerDate.toLocalMillisAtHour(10, 0)
                        if (triggerMillis > nowMillis) {
                            val whenLabel = when (offset) {
                                0 -> "Сегодня заканчивается вклад"
                                1 -> "Завтра заканчивается вклад"
                                else -> "Через $offset дн. заканчивается вклад"
                            }
                            val reqCode = (40000 + deposit.id * 10 + idx).toInt()
                            scheduleSingle(
                                context = context,
                                alarmManager = alarmManager,
                                requestCode = reqCode,
                                triggerMillis = triggerMillis,
                                channelId = NotificationHelper.CHANNEL_DEPOSIT,
                                title = "${deposit.bankName}: ${deposit.title}",
                                body = "$whenLabel (${endDate.formatShortRu()}). Сумма: ${MoneyFormatter.formatKopecks(deposit.principalKopecks)}."
                            )
                            scheduledCodes.add(reqCode.toString())
                            depositAlarms++
                        }
                    }
                } else {
                    val movements = movementsByDepositId[deposit.id].orEmpty()
                    val calc = DepositCalculator.calculate(deposit, today, movements)

                    calc.nextPayoutDate?.let { payoutDate ->
                        offsets.forEachIndexed { idx, offset ->
                            val triggerDate = payoutDate.plusDays(-offset)
                            val triggerMillis = triggerDate.toLocalMillisAtHour(10, 0)
                            if (triggerMillis > nowMillis) {
                                val whenLabel = when (offset) {
                                    0 -> "Сегодня выплата процентов по счёту"
                                    1 -> "Завтра выплата процентов по счёту"
                                    else -> "Через $offset дн. выплата процентов"
                                }
                                val reqCode = (45000 + deposit.id * 10 + idx).toInt()
                                scheduleSingle(
                                    context = context,
                                    alarmManager = alarmManager,
                                    requestCode = reqCode,
                                    triggerMillis = triggerMillis,
                                    channelId = NotificationHelper.CHANNEL_DEPOSIT,
                                    title = "${deposit.bankName}: ${deposit.title}",
                                    body = "$whenLabel (${payoutDate.formatShortRu()}). Ожидаемо: +${MoneyFormatter.formatKopecks(calc.projectedProfitKopecks)}."
                                )
                                scheduledCodes.add(reqCode.toString())
                                depositAlarms++
                            }
                        }
                    }

                    calc.promoEndDate?.takeIf { calc.isPromoActive }?.let { promoEnd ->
                        offsets.forEachIndexed { idx, offset ->
                            val triggerDate = promoEnd.plusDays(-offset)
                            val triggerMillis = triggerDate.toLocalMillisAtHour(10, 15)
                            if (triggerMillis > nowMillis) {
                                val whenLabel = when (offset) {
                                    0 -> "Сегодня заканчивается промо-ставка"
                                    1 -> "Завтра закончится промо-ставка"
                                    else -> "Через $offset дн. закончится промо-ставка"
                                }
                                val reqCode = (50000 + deposit.id * 10 + idx).toInt()
                                scheduleSingle(
                                    context = context,
                                    alarmManager = alarmManager,
                                    requestCode = reqCode,
                                    triggerMillis = triggerMillis,
                                    channelId = NotificationHelper.CHANNEL_DEPOSIT,
                                    title = "${deposit.bankName}: ${deposit.title}",
                                    body = "$whenLabel ${MoneyFormatter.formatRateBps(deposit.promoRateBps ?: calc.effectiveRateBps)} (${promoEnd.formatShortRu()}). Далее базовая ${MoneyFormatter.formatRateBps(deposit.annualRateBps)}."
                                )
                                scheduledCodes.add(reqCode.toString())
                                depositAlarms++
                            }
                        }
                    }

                    calc.plannedEndDate?.let { plannedEnd ->
                        offsets.forEachIndexed { idx, offset ->
                            val triggerDate = plannedEnd.plusDays(-offset)
                            val triggerMillis = triggerDate.toLocalMillisAtHour(10, 30)
                            if (triggerMillis > nowMillis) {
                                val whenLabel = when (offset) {
                                    0 -> "Сегодня плановое закрытие счёта"
                                    1 -> "Завтра плановое закрытие счёта"
                                    else -> "Через $offset дн. плановое закрытие счёта"
                                }
                                val reqCode = (55000 + deposit.id * 10 + idx).toInt()
                                scheduleSingle(
                                    context = context,
                                    alarmManager = alarmManager,
                                    requestCode = reqCode,
                                    triggerMillis = triggerMillis,
                                    channelId = NotificationHelper.CHANNEL_DEPOSIT,
                                    title = "${deposit.bankName}: ${deposit.title}",
                                    body = "$whenLabel (${plannedEnd.formatShortRu()}). Сумма: ${MoneyFormatter.formatKopecks(deposit.principalKopecks)}."
                                )
                                scheduledCodes.add(reqCode.toString())
                                depositAlarms++
                            }
                        }
                    }
                }
            }
        }

        prefs.edit().putStringSet(KEY_ACTIVE_CODES, scheduledCodes).apply()
        AppTelemetry.logEvent(
            name = "alarms_rescheduled",
            params = mapOf(
                "cancelled_count" to previousCodes.size,
                "scheduled_credit" to creditAlarms,
                "scheduled_deposit" to depositAlarms,
                "credit_enabled" to creditEnabled,
                "deposit_enabled" to depositEnabled
            )
        )
    }

    private fun cancelSingle(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int
    ) {
        val intent = Intent(context, KeyDateReminderReceiver::class.java)
        val existing = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
    }

    private fun scheduleSingle(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
        triggerMillis: Long,
        channelId: String,
        title: String,
        body: String
    ) {
        val intent = Intent(context, KeyDateReminderReceiver::class.java).apply {
            putExtra(NotificationHelper.EXTRA_TITLE, title)
            putExtra(NotificationHelper.EXTRA_BODY, body)
            putExtra(NotificationHelper.EXTRA_CHANNEL, channelId)
            putExtra(NotificationHelper.EXTRA_NOTIF_ID, requestCode)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
    }
}
