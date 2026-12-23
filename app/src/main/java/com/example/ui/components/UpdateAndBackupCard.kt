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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import com.example.updater.InAppApkUpdater
import kotlin.math.roundToInt

@Composable
fun UpdateAndBackupCard(
    effectiveGithubRepo: String,
    updateState: AppUpdateState,
    onCheckForUpdates: () -> Unit,
    onStartInAppUpdate: (AppUpdateState.UpdateAvailable) -> Unit = {},
    onCancelInAppUpdate: () -> Unit = {},
    onSaveGithubRepo: (String) -> Unit,
    onExportBackupToUri: (Uri) -> Unit,
    onReadBackupFromUri: (Uri, (Result<BackupSnapshot>) -> Unit) -> Unit,
    onConfirmRestoreBackup: (BackupSnapshot) -> Unit,
    onShowLocalMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val financeColors = LocalFinanceColors.current
    val installedSignatureShort = remember(context) {
        InAppApkUpdater.getInstalledSigningFingerprintShort(context)
    }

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

    val launchBackupExport = {
        val today = CalendarDate.today()
        val fileName = "finnace-backup-%04d-%02d-%02d.json".format(today.year, today.month, today.day)
        exportLauncher.launch(fileName)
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

            // Current version + GitHub repo + signing fingerprint row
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
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                        if (!installedSignatureShort.isNullOrBlank()) {
                            Text(
                                text = "Подпись: $installedSignatureShort",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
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
            val isBusy = updateState is AppUpdateState.Checking ||
                updateState is AppUpdateState.Downloading ||
                updateState is AppUpdateState.Verifying ||
                updateState is AppUpdateState.Installing

            FilledTonalButton(
                onClick = onCheckForUpdates,
                enabled = !isBusy,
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
            UpdateStatePanel(
                updateState = updateState,
                onStartInAppUpdate = onStartInAppUpdate,
                onCancelInAppUpdate = onCancelInAppUpdate,
                onOpenUnknownSourcesSettings = {
                    runCatching {
                        context.startActivity(InAppApkUpdater.createUnknownSourcesSettingsIntent(context))
                    }.onFailure {
                        onShowLocalMessage("Откройте настройки Android → Установка неизвестных приложений → finnace")
                    }
                },
                onOpenExternalReleasePage = { url ->
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }.onFailure {
                        onShowLocalMessage("Не удалось открыть страницу релиза")
                    }
                },
                onTriggerBackupExport = launchBackupExport,
                incomeColor = financeColors.income
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // Local JSON Backup & Restore section (zero storage permissions via SAF)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Резервная копия данных (JSON)",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "Сохраните локальный файл перед переносом на другой телефон или сменой подписи APK.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = launchBackupExport,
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
private fun UpdateStatePanel(
    updateState: AppUpdateState,
    onStartInAppUpdate: (AppUpdateState.UpdateAvailable) -> Unit,
    onCancelInAppUpdate: () -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onOpenExternalReleasePage: (String) -> Unit,
    onTriggerBackupExport: (() -> Unit)?,
    incomeColor: androidx.compose.ui.graphics.Color
) {
    when (updateState) {
        AppUpdateState.Idle -> Unit
        AppUpdateState.Checking -> Unit
        AppUpdateState.NotConfigured -> {
            Text(
                text = "Укажите репозиторий GitHub в формате owner/repo, чтобы обновлять приложение прямо внутри finnace.",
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
                    tint = incomeColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Установлена актуальная версия v${updateState.currentVersion}",
                    style = MaterialTheme.typography.bodySmall,
                    color = incomeColor
                )
            }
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
                        Column {
                            Text(
                                text = "Доступно обновление v${updateState.latestVersion}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            val metaParts = buildList {
                                if (updateState.apkSizeBytes > 0L) {
                                    add(InAppApkUpdater.formatBytesRu(updateState.apkSizeBytes))
                                }
                                when (updateState.signingVariant) {
                                    "release" -> add("постоянный release-ключ")
                                    "debug" -> add("debug-подпись")
                                }
                            }
                            if (metaParts.isNotEmpty()) {
                                Text(
                                    text = metaParts.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (updateState.releaseNotes.isNotBlank()) {
                        Text(
                            text = updateState.releaseNotes.take(320),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Обновление скачается и установится поверх прямо внутри приложения — все счета, карты, вклады и операции сохранятся.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            if (updateState.isDirectApk) {
                                AppTelemetry.logEvent(
                                    name = "inapp_update_clicked",
                                    params = mapOf("latest_version" to updateState.latestVersion),
                                    flushImmediately = true
                                )
                                onStartInAppUpdate(updateState)
                            } else {
                                onOpenExternalReleasePage(updateState.releasePageUrl)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("download_update_apk_btn")
                    ) {
                        Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (updateState.isDirectApk) "Обновить сейчас" else "Открыть релиз на GitHub")
                    }
                }
            }
        }
        is AppUpdateState.Downloading -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("update_downloading_banner")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val fraction = updateState.progressFraction
                    val pctText = fraction?.let { "${(it * 100f).roundToInt()}%" } ?: "…"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Загрузка v${updateState.update.latestVersion} ($pctText)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (updateState.totalBytes > 0L) {
                                "${InAppApkUpdater.formatBytesRu(updateState.bytesDownloaded)} / ${InAppApkUpdater.formatBytesRu(updateState.totalBytes)}"
                            } else {
                                InAppApkUpdater.formatBytesRu(updateState.bytesDownloaded)
                            },
                            style = MoneyTextStyles.caption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (fraction != null) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedButton(
                        onClick = onCancelInAppUpdate,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cancel_update_download_btn")
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Отменить загрузку")
                    }
                }
            }
        }
        is AppUpdateState.Verifying -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Text(
                    text = "Проверяем подпись и совместимость v${updateState.update.latestVersion}…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        is AppUpdateState.Installing -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Text(
                    text = "Запускаем установку v${updateState.update.latestVersion} поверх текущей версии…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        is AppUpdateState.PermissionRequired -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("update_permission_required_banner")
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
                            imageVector = Icons.Outlined.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Нужно разрешение на установку",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Text(
                        text = "APK v${updateState.update.latestVersion} уже скачан и проверен. Включите тумблер «Разрешить установку» для finnace и вернитесь назад — обновление продолжится автоматически.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Button(
                        onClick = onOpenUnknownSourcesSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_install_permission_settings_btn")
                    ) {
                        Text("Открыть разрешение в настройках")
                    }
                }
            }
        }
        is AppUpdateState.SignatureMismatch -> {
            val isLegacyDebugRelease = updateState.releaseSigningVariant == "debug"
            val releaseKeyLabel = when (updateState.releaseSigningVariant) {
                "release" -> "постоянный release-ключ"
                "debug" -> "debug-ключ"
                else -> "ключ релиза"
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("update_signature_mismatch_banner")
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
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "Разные ключи подписи — Android не даст поставить поверх",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "На телефоне: ${updateState.installedFingerprintShort}",
                                style = MoneyTextStyles.caption,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "В релизе v${updateState.update.latestVersion}: ${updateState.apkFingerprintShort} ($releaseKeyLabel)",
                                style = MoneyTextStyles.caption,
                                color = MaterialTheme.colorScheme.error
                            )
                            if (updateState.isPreDownloadCheck) {
                                Text(
                                    text = "Проверено заранее до скачивания APK",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (isLegacyDebugRelease) {
                        Text(
                            text = "Релиз v${updateState.update.latestVersion} на GitHub собран со старым debug-ключом. Настройте постоянные GitHub Secrets (RELEASE_KEYSTORE_BASE64, STORE_PASSWORD, KEY_PASSWORD) и соберите release-версию, чтобы ключ больше никогда не менялся.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Text(
                            text = "Как перейти на постоянный ключ без потери данных (1 раз):\n" +
                                "1. Сохраните JSON-копию кнопкой ниже.\n" +
                                "2. Удалите текущее приложение finnace.\n" +
                                "3. Скачайте и установите release-APK из GitHub, затем восстановите копию.\n" +
                                "После этого все будущие обновления с этим ключом будут ставиться поверх в 1 нажатие!",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (onTriggerBackupExport != null) {
                        Button(
                            onClick = onTriggerBackupExport,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sig_mismatch_backup_btn")
                        ) {
                            Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("1. Сохранить копию (JSON)")
                        }
                    }
                    OutlinedButton(
                        onClick = { onOpenExternalReleasePage(updateState.update.downloadUrl) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sig_mismatch_download_btn")
                    ) {
                        Text("2. Скачать APK из GitHub в Загрузки")
                    }
                }
            }
        }
        is AppUpdateState.VersionDowngrade -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Версия на телефоне новее релиза",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = "Установлен build ${updateState.installedVersionCode}, а в релизе build ${updateState.apkVersionCode}. Android запрещает понижать версию поверх.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        is AppUpdateState.Error -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = updateState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("update_status_error")
                )
                updateState.retryUpdate?.let { retry ->
                    OutlinedButton(
                        onClick = { onStartInAppUpdate(retry) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Попробовать снова")
                    }
                }
            }
        }
    }
}

/**
 * Built-in auto-popup update dialog displayed directly inside finnace when a newer GitHub Release
 * is found on app launch. Handles download progress, verification, permission redirect, and install.
 */
@Composable
fun InAppUpdateDialog(
    updateState: AppUpdateState,
    onStartInAppUpdate: (AppUpdateState.UpdateAvailable) -> Unit,
    onCancelInAppUpdate: () -> Unit,
    onOpenSettingsForBackup: () -> Unit,
    onDismiss: () -> Unit,
    onShowLocalMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val financeColors = LocalFinanceColors.current

    val isActiveState = updateState is AppUpdateState.UpdateAvailable ||
        updateState is AppUpdateState.Downloading ||
        updateState is AppUpdateState.Verifying ||
        updateState is AppUpdateState.PermissionRequired ||
        updateState is AppUpdateState.Installing ||
        updateState is AppUpdateState.SignatureMismatch ||
        updateState is AppUpdateState.VersionDowngrade ||
        (updateState is AppUpdateState.Error && updateState.retryUpdate != null)

    if (!isActiveState) return

    val canDismiss = updateState !is AppUpdateState.Downloading &&
        updateState !is AppUpdateState.Verifying &&
        updateState !is AppUpdateState.Installing

    AlertDialog(
        onDismissRequest = { if (canDismiss) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Outlined.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Обновление finnace") },
        text = {
            UpdateStatePanel(
                updateState = updateState,
                onStartInAppUpdate = onStartInAppUpdate,
                onCancelInAppUpdate = onCancelInAppUpdate,
                onOpenUnknownSourcesSettings = {
                    runCatching {
                        context.startActivity(InAppApkUpdater.createUnknownSourcesSettingsIntent(context))
                    }.onFailure {
                        onShowLocalMessage("Откройте настройки Android → Установка неизвестных приложений → finnace")
                    }
                },
                onOpenExternalReleasePage = { url ->
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }.onFailure {
                        onShowLocalMessage("Не удалось открыть страницу релиза")
                    }
                },
                onTriggerBackupExport = onOpenSettingsForBackup,
                incomeColor = financeColors.income
            )
        },
        confirmButton = {
            if (canDismiss) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("dismiss_inapp_update_dialog_btn")
                ) {
                    Text("Позже")
                }
            }
        }
    )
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
