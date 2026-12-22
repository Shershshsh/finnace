package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.backup.BackupSnapshot
import com.example.domain.CalendarDate
import com.example.telemetry.AppTelemetry
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.MoneyTextStyles
import com.example.updater.AppUpdateState

@Composable
fun UpdateAndBackupCard(
    effectiveGithubRepo: String,
    updateState: AppUpdateState,
    onCheckForUpdates: () -> Unit,
    onSaveGithubRepo: (String) -> Unit,
    onExportBackupToUri: (Uri) -> Unit,
    onReadBackupFromUri: (Uri, (Result<BackupSnapshot>) -> Unit) -> Unit,
    onConfirmRestoreBackup: (BackupSnapshot) -> Unit,
    onShowLocalMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val financeColors = LocalFinanceColors.current

    var showRepoDialog by remember { mutableStateOf(false) }
    var pendingRestoreSnapshot by remember { mutableStateOf<BackupSnapshot?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            onExportBackupToUri(uri)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onReadBackupFromUri(uri) { result ->
                result.onSuccess { snapshot ->
                    pendingRestoreSnapshot = snapshot
                }.onFailure { err ->
                    onShowLocalMessage(err.message ?: "Не удалось прочитать файл копии")
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("updates_backup_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Section header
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
                        imageVector = Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Обновления и резервная копия",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            // Current version + GitHub repo row
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Версия finnace v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                            style = MoneyTextStyles.small,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("app_version_label")
                        )
                        Text(
                            text = if (effectiveGithubRepo.isNotBlank()) {
                                "GitHub: $effectiveGithubRepo"
                            } else {
                                "GitHub не указан — нажмите на карандаш"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { showRepoDialog = true },
                        modifier = Modifier.testTag("edit_github_repo_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Настроить GitHub-репозиторий"
                        )
                    }
                }
            }

            // Update check button
            FilledTonalButton(
                onClick = onCheckForUpdates,
                enabled = updateState !is AppUpdateState.Checking,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("check_updates_btn")
            ) {
                if (updateState is AppUpdateState.Checking) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Проверяем GitHub Releases...")
                } else {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Проверить обновления")
                }
            }

            // Update state display
            when (updateState) {
                AppUpdateState.Idle -> Unit
                AppUpdateState.Checking -> Unit
                AppUpdateState.NotConfigured -> {
                    Text(
                        text = "Укажите репозиторий GitHub в формате owner/repo, чтобы получать новые APK прямо из GitHub Releases.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                is AppUpdateState.UpToDate -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.testTag("update_status_up_to_date")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = financeColors.income,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Установлена актуальная версия v${updateState.currentVersion}",
                            style = MaterialTheme.typography.bodySmall,
                            color = financeColors.income
                        )
                    }
                }
                is AppUpdateState.Error -> {
                    Text(
                        text = updateState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("update_status_error")
                    )
                }
                is AppUpdateState.UpdateAvailable -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("update_available_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudDownload,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Доступно обновление v${updateState.latestVersion}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            if (updateState.releaseNotes.isNotBlank()) {
                                Text(
                                    text = updateState.releaseNotes.take(360),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "APK установится поверх текущей версии — все счета, операции, кредитки, вклады и напоминания сохранятся.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    AppTelemetry.logEvent(
                                        name = "update_download_opened",
                                        params = mapOf(
                                            "latest_version" to updateState.latestVersion,
                                            "is_direct_apk" to updateState.isDirectApk,
                                            "url" to updateState.downloadUrl
                                        ),
                                        flushImmediately = true
                                    )
                                    runCatching {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(updateState.downloadUrl))
                                        context.startActivity(intent)
                                    }.onFailure {
                                        onShowLocalMessage("Не удалось открыть браузер для загрузки")
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("download_update_apk_btn")
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (updateState.isDirectApk) "Скачать APK" else "Открыть релиз на GitHub")
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // Local JSON Backup & Restore section (zero storage permissions via SAF)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Резервная копия данных (JSON)",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "Сохраните локальный файл перед переносом на другой телефон или крупным обновлением.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val today = CalendarDate.today()
                        val fileName = "finnace-backup-%04d-%02d-%02d.json".format(today.year, today.month, today.day)
                        exportLauncher.launch(fileName)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("backup_export_btn")
                ) {
                    Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Сохранить", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("backup_import_btn")
                ) {
                    Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Восстановить", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    if (showRepoDialog) {
        GithubRepoConfigDialog(
            initialRepo = effectiveGithubRepo,
            onDismiss = { showRepoDialog = false },
            onSave = { slug ->
                onSaveGithubRepo(slug)
                showRepoDialog = false
            }
        )
    }

    pendingRestoreSnapshot?.let { snapshot ->
        AlertDialog(
            onDismissRequest = { pendingRestoreSnapshot = null },
            title = { Text("Восстановить резервную копию?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Текущие данные в приложении будут полностью заменены данными из выбранного файла:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "• Счетов: ${snapshot.accounts.size}\n" +
                            "• Операций: ${snapshot.transactions.size}\n" +
                            "• Кредитных карт: ${snapshot.creditCards.size}\n" +
                            "• Вкладов: ${snapshot.deposits.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onConfirmRestoreBackup(snapshot)
                        pendingRestoreSnapshot = null
                    },
                    modifier = Modifier.testTag("backup_restore_confirm_btn")
                ) {
                    Text("Восстановить")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreSnapshot = null }) {
                    Text("Отмена")
                }
            }
        )
    }
}

@Composable
private fun GithubRepoConfigDialog(
    initialRepo: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var repoInput by remember(initialRepo) { mutableStateOf(initialRepo) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Репозиторий обновлений GitHub") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Введите адрес репозитория в формате owner/repo или вставьте ссылку на GitHub.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = repoInput,
                    onValueChange = { repoInput = it },
                    label = { Text("owner/repo") },
                    placeholder = { Text("username/finnace") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("github_repo_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(repoInput) },
                modifier = Modifier.testTag("github_repo_save_btn")
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}
