package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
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
import android.net.Uri
import com.example.data.backup.BackupSnapshot
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.TransactionType
import com.example.domain.BankPresets
import com.example.domain.MoneyFormatter
import com.example.notifications.NotificationHelper
import com.example.telemetry.AppTelemetry
import com.example.ui.BalanceUiState
import com.example.ui.components.CategoryIcons
import com.example.ui.components.UpdateAndBackupCard
import com.example.ui.theme.MoneyTextStyles
import com.example.updater.AppUpdateState

@Composable
fun AccountsSettingsScreen(
    uiState: BalanceUiState,
    onAddAccount: () -> Unit,
    onEditAccount: (AccountEntity) -> Unit,
    onArchiveAccount: (Long, Boolean) -> Unit,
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
    var hasNotifPermission by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }
    var showCategoryDialog by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
        AppTelemetry.logEvent("notification_permission_result", mapOf("granted" to granted), flushImmediately = true)
        onShowLocalMessage(
            if (granted) "Уведомления разрешены" else "Разрешение на уведомления не выдано"
        )
    }

    val activeAccounts = remember(uiState.allAccounts) { uiState.allAccounts.filter { !it.isArchived } }
    val archivedAccounts = remember(uiState.allAccounts) { uiState.allAccounts.filter { it.isArchived } }
    val customCategories = remember(uiState.categories) { uiState.categories.filter { it.isCustom } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        item(key = "settings_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Счета и настройки",
                        style = MaterialTheme.typography.headlineLarge
                    )
                    Text(
                        text = "Банки, категории и уведомления",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = onAddAccount,
                    modifier = Modifier.testTag("settings_add_account_btn")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Счёт")
                }
            }
        }

        // Active Accounts List
        item(key = "accounts_list") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Активные счета и карты (${activeAccounts.size})", style = MaterialTheme.typography.titleMedium)
                    if (activeAccounts.isEmpty()) {
                        Text(
                            text = "Счета ещё не добавлены. Нажмите «+ Счёт», чтобы добавить карты Т-Банка, Сбера, Альфа-Банка, ВТБ или наличные.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        activeAccounts.forEachIndexed { idx, acc ->
                            AccountSettingsRow(
                                account = acc,
                                onEdit = { onEditAccount(acc) },
                                onToggleArchive = { onArchiveAccount(acc.id, true) }
                            )
                            if (idx < activeAccounts.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            }
                        }
                    }
                }
            }
        }

        // Archived Accounts (if any)
        if (archivedAccounts.isNotEmpty()) {
            item(key = "archived_accounts") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Архив (${archivedAccounts.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        archivedAccounts.forEach { acc ->
                            val isOrphanedCredit = acc.type == AccountType.CREDIT &&
                                uiState.creditCards.none { it.card.accountId == acc.id }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(acc.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = if (isOrphanedCredit) {
                                            "${acc.bankName} • Удалённая кредитка"
                                        } else {
                                            "${acc.bankName} • ${MoneyFormatter.formatKopecks(acc.balanceKopecks)}"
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

        // Key-Date Notifications Settings
        item(key = "notifications_section") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text("Уведомления о ключевых датах", style = MaterialTheme.typography.titleMedium)
                    }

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
                            Text("Кредитная карусель", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Напоминать о минимальных платежах и конце грейса",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.preferences.creditRemindersEnabled,
                            onCheckedChange = onCreditRemindersToggle
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Сроки вкладов", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "За 7, 3, 1 день и в день закрытия вклада",
                                style = MaterialTheme.typography.bodySmall,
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

        // Custom Categories Management
        item(key = "categories_section") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Свои категории", style = MaterialTheme.typography.titleMedium)
                        TextButton(
                            onClick = { showCategoryDialog = true },
                            modifier = Modifier.testTag("add_custom_category_btn")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Создать")
                        }
                    }
                    if (customCategories.isEmpty()) {
                        Text(
                            text = "Базовые категории уже настроены. При желании добавьте собственные категории трат или доходов.",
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
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = CategoryIcons.forKey(cat.iconKey),
                                        contentDescription = cat.name,
                                        tint = Color(cat.colorHex),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text(cat.name, style = MaterialTheme.typography.titleSmall)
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
                                        tint = MaterialTheme.colorScheme.error
                                    )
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
private fun AccountSettingsRow(
    account: AccountEntity,
    onEdit: () -> Unit,
    onToggleArchive: () -> Unit
) {
    val bankColor = Color(account.colorHex)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(bankColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = BankPresets.shortCodeForBank(account.bankName),
                style = MaterialTheme.typography.labelLarge,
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
                text = "${account.bankName} • ${AccountType.labelRu(account.type)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = MoneyFormatter.formatKopecks(account.balanceKopecks),
            style = MoneyTextStyles.small
        )
        if (account.type != AccountType.CREDIT) {
            IconButton(onClick = onEdit) {
                Icon(Icons.Outlined.Edit, contentDescription = "Изменить счёт", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onToggleArchive) {
                Icon(Icons.Outlined.Archive, contentDescription = "В архив", modifier = Modifier.size(18.dp))
            }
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
