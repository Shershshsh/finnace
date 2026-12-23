package com.example.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.backup.BackupSnapshot
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CreditCardEntity
import com.example.data.local.TransactionType
import com.example.domain.BankPresets
import com.example.domain.CreditCardStatus
import com.example.domain.MoneyFormatter
import com.example.notifications.NotificationHelper
import com.example.telemetry.AppTelemetry
import com.example.ui.BalanceUiState
import com.example.ui.components.CategoryIcons
import com.example.ui.components.UpdateAndBackupCard
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.MoneyTextStyles
import com.example.updater.AppUpdateState

@Composable
fun AccountsSettingsScreen(
    uiState: BalanceUiState,
    onAddAccount: () -> Unit,
    onEditAccount: (AccountEntity) -> Unit,
    onArchiveAccount: (Long, Boolean) -> Unit,
    onAddCreditCard: () -> Unit = {},
    onEditCreditCard: (CreditCardEntity) -> Unit = {},
    onAddCategory: (name: String, type: String, iconKey: String, colorHex: Long) -> Unit,
    onDeleteCategory: (Long) -> Unit,
    onCreditRemindersToggle: (Boolean) -> Unit,
    onDepositRemindersToggle: (Boolean) -> Unit,
    onShowLocalMessage: (String) -> Unit,
    updateState: AppUpdateState = AppUpdateState.Idle,
    onCheckForUpdates: () -> Unit = {},
    onStartInAppUpdate: (AppUpdateState.UpdateAvailable) -> Unit = {},
    onCancelInAppUpdate: () -> Unit = {},
    onSaveGithubRepo: (String) -> Unit = {},
    onExportBackupToUri: (Uri) -> Unit = {},
    onReadBackupFromUri: (Uri, (Result<BackupSnapshot>) -> Unit) -> Unit = { _, _ -> },
    onConfirmRestoreBackup: (BackupSnapshot) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val financeColors = LocalFinanceColors.current
    var hasNotifPermission by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }
    var showCategoryDialog by remember { mutableStateOf(false) }

    var showArchived by remember { mutableStateOf(false) }
    var showNotifications by remember { mutableStateOf(false) }
    var showCategories by remember { mutableStateOf(false) }
    var debitExpanded by remember { mutableStateOf(true) }
    var creditExpanded by remember { mutableStateOf(true) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
        AppTelemetry.logEvent("notification_permission_result", mapOf("granted" to granted), flushImmediately = true)
        onShowLocalMessage(
            if (granted) "Уведомления разрешены" else "Разрешение на уведомления не выдано"
        )
    }

    val debitAccounts = remember(uiState.allAccounts) {
        uiState.allAccounts.filter { !it.isArchived && it.type != AccountType.CREDIT }
    }
    val creditAccounts = remember(uiState.allAccounts) {
        uiState.allAccounts.filter { !it.isArchived && it.type == AccountType.CREDIT }
    }
    val creditStatusByAccountId = remember(uiState.creditCards) {
        uiState.creditCards.associateBy { it.card.accountId }
    }
    val archivedAccounts = remember(uiState.allAccounts) { uiState.allAccounts.filter { it.isArchived } }
    val customCategories = remember(uiState.categories) { uiState.categories.filter { it.isCustom } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Compact Header
        item(key = "settings_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Счета и настройки",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = onAddAccount,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.testTag("settings_add_account_btn")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Счёт")
                }
            }
        }

        // GROUP 1: Debit, Savings & Cash Accounts ("Дебетовые и наличные")
        item(key = "debit_accounts_list") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_debit_accounts_section")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { debitExpanded = !debitExpanded }
                            .padding(vertical = 4.dp)
                            .testTag("settings_debit_toggle"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AccountBalanceWallet,
                                contentDescription = null,
                                tint = financeColors.income,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Дебетовые и наличные (${debitAccounts.size})",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = MoneyFormatter.formatCompactKopecks(uiState.ownFundsKopecks),
                                style = MoneyTextStyles.small,
                                color = financeColors.income
                            )
                            IconButton(onClick = { debitExpanded = !debitExpanded }) {
                                Icon(
                                    imageVector = if (debitExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = if (debitExpanded) "Свернуть дебетовые счета" else "Развернуть дебетовые счета",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = debitExpanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (debitAccounts.isEmpty()) {
                                Text(
                                    text = "Собственные счета ещё не добавлены. Нажмите «+ Счёт», чтобы добавить карты Т-Банка, Сбера, Альфа-Банка или наличные.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                debitAccounts.forEachIndexed { idx, acc ->
                                    DebitAccountSettingsRow(
                                        account = acc,
                                        onEdit = { onEditAccount(acc) },
                                        onToggleArchive = { onArchiveAccount(acc.id, true) }
                                    )
                                    if (idx < debitAccounts.lastIndex) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // GROUP 2: Credit Card Accounts ("Кредитные карты", 1:1 synced with Carousel)
        item(key = "credit_accounts_list") {
            val totalCreditDebt = creditAccounts.sumOf { creditStatusByAccountId[it.id]?.card?.currentDebtKopecks ?: (-it.balanceKopecks).coerceAtLeast(0L) }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_credit_accounts_section")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { creditExpanded = !creditExpanded }
                            .padding(vertical = 4.dp)
                            .testTag("settings_credit_toggle"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CreditCard,
                                contentDescription = null,
                                tint = financeColors.expense,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "Кредитные карты (${creditAccounts.size})",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (creditExpanded) "Синхронизированы с «Каруселью»" else "Долг: −${MoneyFormatter.formatCompactKopecks(totalCreditDebt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (creditExpanded) MaterialTheme.colorScheme.onSurfaceVariant else financeColors.expense
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = onAddCreditCard,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.testTag("settings_add_credit_card_btn")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("Кредитка", style = MaterialTheme.typography.labelMedium)
                            }
                            IconButton(onClick = { creditExpanded = !creditExpanded }) {
                                Icon(
                                    imageVector = if (creditExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = if (creditExpanded) "Свернуть кредитные карты" else "Развернуть кредитные карты",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = creditExpanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (creditAccounts.isEmpty()) {
                                Text(
                                    text = "Кредитных карт пока нет. Добавьте кредитку здесь или в разделе «Карусель» — она автоматически появится в обоих местах.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                creditAccounts.forEachIndexed { idx, acc ->
                                    val status = creditStatusByAccountId[acc.id]
                                    CreditAccountSettingsRow(
                                        account = acc,
                                        status = status,
                                        onEdit = {
                                            if (status != null) {
                                                onEditCreditCard(status.card)
                                            } else {
                                                onEditAccount(acc)
                                            }
                                        }
                                    )
                                    if (idx < creditAccounts.lastIndex) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Collapsible Archived Accounts (if any)
        if (archivedAccounts.isNotEmpty()) {
            item(key = "archived_accounts") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showArchived = !showArchived }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Архив счетов (${archivedAccounts.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(
                                imageVector = if (showArchived) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = if (showArchived) "Свернуть архив" else "Открыть архив",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        AnimatedVisibility(visible = showArchived) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                archivedAccounts.forEach { acc ->
                                    val isOrphanedCredit = acc.type == AccountType.CREDIT &&
                                        uiState.creditCards.none { it.card.accountId == acc.id }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(acc.name, style = MaterialTheme.typography.bodySmall)
                                            Text(
                                                text = if (isOrphanedCredit) {
                                                    "${acc.bankName} · Удалённая кредитка"
                                                } else {
                                                    "${acc.bankName} · ${MoneyFormatter.formatKopecks(acc.balanceKopecks)}"
                                                },
                                                style = MoneyTextStyles.caption,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (!isOrphanedCredit) {
                                            IconButton(onClick = { onArchiveAccount(acc.id, false) }) {
                                                Icon(Icons.Outlined.Unarchive, contentDescription = "Восстановить счёт")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Collapsible Key-Date Notifications Settings
        item(key = "notifications_section") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showNotifications = !showNotifications }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text("Уведомления", style = MaterialTheme.typography.titleSmall)
                                val summary = when {
                                    uiState.preferences.creditRemindersEnabled && uiState.preferences.depositRemindersEnabled -> "Кредитки и вклады включены"
                                    uiState.preferences.creditRemindersEnabled -> "Только кредитки"
                                    uiState.preferences.depositRemindersEnabled -> "Только вклады"
                                    else -> "Выключены"
                                }
                                Text(
                                    text = summary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = if (showNotifications) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (showNotifications) "Свернуть уведомления" else "Настроить уведомления",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AnimatedVisibility(visible = showNotifications) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                OutlinedButton(
                                    onClick = {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("request_notif_permission_btn")
                                ) {
                                    Text("Разрешить системные уведомления")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Кредитная карусель", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = "Мин. платежи и конец грейса",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = uiState.preferences.creditRemindersEnabled,
                                    onCheckedChange = onCreditRemindersToggle
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Сроки вкладов и %", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = "За 7, 3, 1 день и в день события",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = uiState.preferences.depositRemindersEnabled,
                                    onCheckedChange = onDepositRemindersToggle
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    if (!NotificationHelper.hasNotificationPermission(context) &&
                                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                    ) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        val shown = NotificationHelper.showNotification(
                                            context = context,
                                            channelId = NotificationHelper.CHANNEL_DEPOSIT,
                                            notificationId = 9999,
                                            title = "finnace: напоминания активны",
                                            body = "Уведомления о платежах по кредиткам и закрытии вкладов работают корректно."
                                        )
                                        AppTelemetry.logEvent("notification_test_sent", mapOf("shown" to shown))
                                        onShowLocalMessage(
                                            if (shown) "Тестовое уведомление отправлено"
                                            else "Разрешите уведомления в настройках Android"
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("send_test_notification_btn")
                            ) {
                                Text("Проверить уведомление")
                            }
                        }
                    }
                }
            }
        }

        // Collapsible Custom Categories Management
        item(key = "categories_section") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showCategories = !showCategories }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Category,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("Свои категории (${customCategories.size})", style = MaterialTheme.typography.titleSmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { showCategoryDialog = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.testTag("add_custom_category_btn")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("Создать", style = MaterialTheme.typography.labelMedium)
                            }
                            Icon(
                                imageVector = if (showCategories) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = if (showCategories) "Свернуть категории" else "Показать категории",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    AnimatedVisibility(visible = showCategories) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            if (customCategories.isEmpty()) {
                                Text(
                                    text = "Базовые категории уже настроены. Нажмите «Создать», чтобы добавить свою.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                customCategories.forEach { cat ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = CategoryIcons.forKey(cat.iconKey),
                                                contentDescription = cat.name,
                                                tint = Color(cat.colorHex),
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column {
                                                Text(cat.name, style = MaterialTheme.typography.labelLarge)
                                                Text(
                                                    text = if (cat.type == TransactionType.INCOME) "Доход" else "Расход",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        IconButton(onClick = { onDeleteCategory(cat.id) }) {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = "Удалить категорию",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Seamless Updates (GitHub Releases) & Local JSON Backup
        item(key = "updates_backup_section") {
            UpdateAndBackupCard(
                effectiveGithubRepo = uiState.effectiveGithubRepo,
                updateState = updateState,
                onCheckForUpdates = onCheckForUpdates,
                onStartInAppUpdate = onStartInAppUpdate,
                onCancelInAppUpdate = onCancelInAppUpdate,
                onSaveGithubRepo = onSaveGithubRepo,
                onExportBackupToUri = onExportBackupToUri,
                onReadBackupFromUri = onReadBackupFromUri,
                onConfirmRestoreBackup = onConfirmRestoreBackup,
                onShowLocalMessage = onShowLocalMessage
            )
        }
    }

    if (showCategoryDialog) {
        CustomCategoryDialog(
            onDismiss = { showCategoryDialog = false },
            onSave = { name, type, iconKey, colorHex ->
                onAddCategory(name, type, iconKey, colorHex)
                showCategoryDialog = false
            }
        )
    }
}

@Composable
private fun DebitAccountSettingsRow(
    account: AccountEntity,
    onEdit: () -> Unit,
    onToggleArchive: () -> Unit
) {
    val bankColor = Color(account.colorHex)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(bankColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = BankPresets.shortCodeForBank(account.bankName),
                style = MaterialTheme.typography.labelMedium,
                color = bankColor
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = account.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${account.bankName} · ${AccountType.labelRu(account.type)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = MoneyFormatter.formatKopecks(account.balanceKopecks),
            style = MoneyTextStyles.small
        )
        IconButton(onClick = onEdit) {
            Icon(Icons.Outlined.Edit, contentDescription = "Изменить счёт", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onToggleArchive) {
            Icon(Icons.Outlined.Archive, contentDescription = "В архив", modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun CreditAccountSettingsRow(
    account: AccountEntity,
    status: CreditCardStatus?,
    onEdit: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val bankColor = Color(account.colorHex)
    val debt = status?.card?.currentDebtKopecks ?: 0L
    val limit = status?.card?.creditLimitKopecks ?: account.balanceKopecks

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onEdit)
            .padding(vertical = 2.dp)
            .testTag("settings_credit_row_${account.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(bankColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = BankPresets.shortCodeForBank(account.bankName),
                style = MaterialTheme.typography.labelMedium,
                color = bankColor
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = account.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (debt > 0L) {
                    "${account.bankName} · Долг ${MoneyFormatter.formatCompactKopecks(debt)} из ${MoneyFormatter.formatCompactKopecks(limit)}"
                } else {
                    "${account.bankName} · Лимит ${MoneyFormatter.formatCompactKopecks(limit)}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (debt > 0L) financeColors.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = MoneyFormatter.formatCompactKopecks(account.balanceKopecks),
                style = MoneyTextStyles.small,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "доступно",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onEdit) {
            Icon(Icons.Outlined.Edit, contentDescription = "Условия кредитной карты", modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun CustomCategoryDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, type: String, iconKey: String, colorHex: Long) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(TransactionType.EXPENSE) }
    var selectedIcon by remember { mutableStateOf(CategoryIcons.selectableKeys.first().first) }
    val palette = remember {
        listOf(0xFF059669L, 0xFF2563EBL, 0xFFF97316L, 0xFFDC2626L, 0xFF7C3AEDL, 0xFF0D9488L, 0xFFEC4899L)
    }
    var selectedColor by remember { mutableStateOf(palette.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новая категория") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == TransactionType.EXPENSE,
                        onClick = { type = TransactionType.EXPENSE },
                        label = { Text("Расход") }
                    )
                    FilterChip(
                        selected = type == TransactionType.INCOME,
                        onClick = { type = TransactionType.INCOME },
                        label = { Text("Доход") }
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название категории") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Иконка", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CategoryIcons.selectableKeys) { (key, label) ->
                        val active = selectedIcon == key
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) Color(selectedColor).copy(alpha = 0.2f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (active) Color(selectedColor) else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedIcon = key }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = CategoryIcons.forKey(key),
                                    contentDescription = label,
                                    tint = if (active) Color(selectedColor) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
                Text("Цвет", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    palette.forEach { hex ->
                        val active = selectedColor == hex
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .clickable { selectedColor = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (active) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), type, selectedIcon, selectedColor) },
                enabled = name.isNotBlank()
            ) {
                Text("Создать")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
