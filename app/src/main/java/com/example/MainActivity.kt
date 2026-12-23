package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.domain.CalendarDate
import com.example.data.local.AccountEntity
import com.example.data.local.AppDatabase
import com.example.data.local.CreditCardEntity
import com.example.data.local.PreferencesStore
import com.example.data.local.ThemeMode
import com.example.data.local.TransactionType
import com.example.data.repository.FinanceRepository
import com.example.telemetry.AppTelemetry
import com.example.ui.BalanceViewModel
import com.example.ui.QuickAddPrefill
import com.example.ui.components.AccountEditorDialog
import com.example.ui.components.CreditCardEditorSheet
import com.example.ui.components.InAppUpdateDialog
import com.example.ui.components.QuickTransactionSheet
import com.example.ui.screens.AccountsSettingsScreen
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.CarouselScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.theme.BalanceTheme
import com.example.updater.InAppApkUpdater
import com.example.updater.InstallStatusEvent
import kotlinx.coroutines.launch

private enum class MainTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    OVERVIEW("overview", R.string.nav_overview, Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    CAROUSEL("carousel", R.string.nav_carousel, Icons.Filled.CreditCard, Icons.Outlined.CreditCard),
    ANALYTICS("analytics", R.string.nav_analytics, Icons.Filled.DonutLarge, Icons.Outlined.DonutLarge),
    ACCOUNTS("accounts", R.string.nav_accounts, Icons.Filled.Tune, Icons.Outlined.Tune)
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )

        val repository = FinanceRepository(
            context = applicationContext,
            database = AppDatabase.getInstance(applicationContext),
            preferencesStore = PreferencesStore(applicationContext)
        )

        setContent {
            val viewModel: BalanceViewModel = viewModel(
                factory = BalanceViewModel.Factory(repository)
            )

            BalanceTheme(themeMode = ThemeMode.LIGHT) {
                BalanceAppShell(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun BalanceAppShell(
    viewModel: BalanceViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val showUpdatePromptDialog by viewModel.showUpdatePromptDialog.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableStateOf(MainTab.OVERVIEW) }
    var carouselSubTab by remember { mutableIntStateOf(0) }
    var analyticsMainTab by remember { mutableIntStateOf(0) }

    var showQuickAdd by remember { mutableStateOf(false) }
    var quickAddPrefill by remember { mutableStateOf(QuickAddPrefill()) }

    var showAccountDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var preselectedBank by remember { mutableStateOf<String?>(null) }

    var showSharedCreditCardSheet by remember { mutableStateOf(false) }
    var editingSharedCreditCard by remember { mutableStateOf<CreditCardEntity?>(null) }

    fun selectTab(tab: MainTab, source: String) {
        if (currentTab != tab) {
            AppTelemetry.logEvent(
                name = "tab_selected",
                params = mapOf("from_tab" to currentTab.route, "to_tab" to tab.route, "source" to source)
            )
            AppTelemetry.updateEnvironment(mapOf("active_tab" to tab.route))
            currentTab = tab
        }
    }

    fun openQuickAdd(prefill: QuickAddPrefill, source: String) {
        quickAddPrefill = prefill
        showQuickAdd = true
        AppTelemetry.logEvent(
            name = "tx_sheet_opened",
            params = mapOf(
                "source" to source,
                "mode" to if (prefill.editingTransactionId != null) "edit" else "new",
                "prefill_type" to prefill.type,
                "editing_tx_id" to prefill.editingTransactionId,
                "prefill_amount_rub" to prefill.amountKopecks?.let { AppTelemetry.formatRubles(it) }
            )
        )
    }

    LaunchedEffect(Unit) {
        AppTelemetry.updateEnvironment(mapOf("active_tab" to currentTab.route))
        InAppApkUpdater.cleanupCachedUpdates(context)
        viewModel.checkForUpdates(
            silent = true,
            installedCertDigests = InAppApkUpdater.getInstalledSigningSha256Digests(context)
        )
        launch {
            InAppApkUpdater.installEvents.collect { event ->
                if (event is InstallStatusEvent.PendingUserAction) {
                    runCatching {
                        context.startActivity(event.confirmIntent)
                    }.onFailure { err ->
                        AppTelemetry.logError("inapp_update_confirm", "Failed to launch PackageInstaller confirmation", err)
                        snackbarHostState.showSnackbar("Не удалось открыть системное окно обновления")
                    }
                }
            }
        }
        viewModel.messages.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = msg.text,
                actionLabel = if (msg.undoTransactionId != null) "Отменить" else null,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && msg.undoTransactionId != null) {
                viewModel.deleteTransaction(msg.undoTransactionId, source = "snackbar_undo")
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.refreshToday()
                    viewModel.resumePendingInstallIfPermitted(context)
                    AppTelemetry.logEvent(
                        name = "app_lifecycle_resume",
                        params = mapOf("active_tab" to currentTab.route)
                    )
                }
                Lifecycle.Event.ON_STOP -> {
                    AppTelemetry.logEvent(
                        name = "app_lifecycle_stop",
                        params = mapOf("active_tab" to currentTab.route),
                        flushImmediately = true
                    )
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (currentTab != MainTab.OVERVIEW) {
        BackHandler {
            AppTelemetry.logEvent(
                name = "back_pressed_to_overview",
                params = mapOf("from_tab" to currentTab.route)
            )
            selectTab(MainTab.OVERVIEW, source = "system_back")
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    androidx.compose.foundation.layout.Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectTab(tab, source = "bottom_bar") },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag("nav_tab_${tab.route}")
                                )
                            }
                        }
                    }
                }
            },
            floatingActionButton = {
                if (!useRail && currentTab != MainTab.CAROUSEL) {
                    FloatingActionButton(
                        onClick = { openQuickAdd(QuickAddPrefill(), source = "fab") },
                        shape = CircleShape,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_quick_add")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = stringResource(R.string.action_add_transaction)
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        header = if (currentTab != MainTab.CAROUSEL) {
                            {
                                FloatingActionButton(
                                    onClick = { openQuickAdd(QuickAddPrefill(), source = "rail_fab") },
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier
                                        .padding(top = 8.dp, bottom = 8.dp)
                                        .testTag("rail_fab_quick_add")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = stringResource(R.string.action_add_transaction)
                                    )
                                }
                            }
                        } else {
                            null
                        }
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectTab(tab, source = "nav_rail") },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("rail_tab_${tab.route}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxSize()
                    ) {
                        when (currentTab) {
                            MainTab.OVERVIEW -> OverviewScreen(
                                uiState = uiState,
                                onQuickAddClick = { openQuickAdd(QuickAddPrefill(), source = "overview_empty") },
                                onAddAccountClick = { bank ->
                                    editingAccount = null
                                    preselectedBank = bank
                                    showAccountDialog = true
                                    AppTelemetry.logEvent(
                                        "account_editor_opened",
                                        mapOf("mode" to "new", "preselected_bank" to bank, "source" to "overview")
                                    )
                                },
                                onOpenScheduleClick = {
                                    carouselSubTab = 1
                                    selectTab(MainTab.CAROUSEL, source = "urgent_banner")
                                },
                                onEditTransaction = { tx ->
                                    openQuickAdd(
                                        QuickAddPrefill(
                                            editingTransactionId = tx.id,
                                            type = tx.type,
                                            sourceAccountId = tx.accountId,
                                            targetAccountId = tx.targetAccountId,
                                            categoryId = tx.categoryId,
                                            amountKopecks = tx.amountKopecks,
                                            date = CalendarDate.fromEpochMillis(tx.timestampMillis),
                                            note = tx.note
                                        ),
                                        source = "overview_edit"
                                    )
                                },
                                onDeleteTransaction = { txId -> viewModel.deleteTransaction(txId, source = "dialog") }
                            )

                            MainTab.CAROUSEL -> CarouselScreen(
                                uiState = uiState,
                                initialSubTab = carouselSubTab,
                                onPayCreditCard = { cardAccountId, amount, note ->
                                    openQuickAdd(
                                        QuickAddPrefill(
                                            type = TransactionType.TRANSFER,
                                            targetAccountId = cardAccountId,
                                            amountKopecks = amount,
                                            note = note
                                        ),
                                        source = "carousel_pay_credit"
                                    )
                                },
                                onMarkMinPaymentMade = viewModel::markMinPaymentMade,
                                onSaveCreditCard = viewModel::saveCreditCard,
                                onDeleteCreditCard = viewModel::deleteCreditCard,
                                onSaveDeposit = viewModel::saveDeposit,
                                onToggleDepositClosed = viewModel::toggleDepositClosed,
                                onDeleteDeposit = viewModel::deleteDeposit,
                                onAddSavingsMovement = viewModel::addSavingsMovement,
                                onDeleteSavingsMovement = viewModel::deleteSavingsMovement,
                                onOpenCarouselAnalytics = {
                                    analyticsMainTab = 1
                                    selectTab(MainTab.ANALYTICS, source = "carousel_analytics_pill")
                                }
                            )

                            MainTab.ANALYTICS -> AnalyticsScreen(
                                uiState = uiState,
                                initialMainTab = analyticsMainTab,
                                onSelectPeriod = viewModel::setAnalyticsPeriod,
                                onShiftPeriod = viewModel::shiftAnalyticsPeriod,
                                onOpenCarouselSubTab = { subTab ->
                                    carouselSubTab = subTab
                                    selectTab(MainTab.CAROUSEL, source = "carousel_analytics_jump")
                                }
                            )

                            MainTab.ACCOUNTS -> AccountsSettingsScreen(
                                uiState = uiState,
                                onAddAccount = {
                                    editingAccount = null
                                    preselectedBank = null
                                    showAccountDialog = true
                                    AppTelemetry.logEvent(
                                        "account_editor_opened",
                                        mapOf("mode" to "new", "source" to "settings")
                                    )
                                },
                                onEditAccount = { acc ->
                                    editingAccount = acc
                                    preselectedBank = null
                                    showAccountDialog = true
                                    AppTelemetry.logEvent(
                                        "account_editor_opened",
                                        mapOf("mode" to "edit", "account_id" to acc.id, "bank" to acc.bankName)
                                    )
                                },
                                onArchiveAccount = viewModel::archiveAccount,
                                onAddCreditCard = {
                                    editingSharedCreditCard = null
                                    showSharedCreditCardSheet = true
                                    AppTelemetry.logEvent("card_editor_opened", mapOf("mode" to "new", "source" to "settings"))
                                },
                                onEditCreditCard = { card ->
                                    editingSharedCreditCard = card
                                    showSharedCreditCardSheet = true
                                    AppTelemetry.logEvent(
                                        "card_editor_opened",
                                        mapOf("mode" to "edit", "card_id" to card.id, "source" to "settings")
                                    )
                                },
                                onAddCategory = viewModel::addCustomCategory,
                                onDeleteCategory = viewModel::deleteCustomCategory,
                                onCreditRemindersToggle = viewModel::setCreditRemindersEnabled,
                                onDepositRemindersToggle = viewModel::setDepositRemindersEnabled,
                                onShowLocalMessage = { message ->
                                    scope.launch {
                                        snackbarHostState.showSnackbar(message)
                                    }
                                },
                                updateState = updateState,
                                onCheckForUpdates = {
                                    viewModel.checkForUpdates(
                                        silent = false,
                                        installedCertDigests = InAppApkUpdater.getInstalledSigningSha256Digests(context)
                                    )
                                },
                                onStartInAppUpdate = { update -> viewModel.startInAppUpdate(context, update) },
                                onCancelInAppUpdate = viewModel::cancelInAppUpdate,
                                onSaveGithubRepo = viewModel::saveGithubRepo,
                                onExportBackupToUri = { uri ->
                                    viewModel.exportBackupToUri(context.contentResolver, uri)
                                },
                                onReadBackupFromUri = { uri, onLoaded ->
                                    viewModel.readBackupPreviewFromUri(context.contentResolver, uri, onLoaded)
                                },
                                onConfirmRestoreBackup = viewModel::restoreBackupSnapshot
                            )
                        }
                    }
                }
            }
        }
    }

    if (showQuickAdd) {
        val rankedAccounts = uiState.usageRanked.allAccountsByUsage.ifEmpty { uiState.activeAccounts }
        val rankedCategories = remember(uiState.usageRanked, uiState.categories) {
            val combined = uiState.usageRanked.expenseCategoriesByUsage + uiState.usageRanked.incomeCategoriesByUsage
            combined.ifEmpty { uiState.categories }
        }
        val sheetAccounts = remember(rankedAccounts, uiState.allAccounts, quickAddPrefill) {
            val activeIds = rankedAccounts.mapTo(HashSet()) { it.id }
            val extras = listOfNotNull(quickAddPrefill.sourceAccountId, quickAddPrefill.targetAccountId)
                .filter { it !in activeIds }
                .mapNotNull { id -> uiState.allAccounts.firstOrNull { it.id == id } }
            rankedAccounts + extras
        }
        QuickTransactionSheet(
            accounts = sheetAccounts,
            categories = rankedCategories,
            prefill = quickAddPrefill,
            today = uiState.today,
            onDismiss = {
                AppTelemetry.logEvent("tx_sheet_dismissed", mapOf("was_editing" to (quickAddPrefill.editingTransactionId != null)))
                showQuickAdd = false
            },
            onRequestCreateAccount = {
                showQuickAdd = false
                editingAccount = null
                preselectedBank = null
                showAccountDialog = true
                AppTelemetry.logEvent("account_editor_opened", mapOf("mode" to "new", "source" to "quick_add_empty"))
            },
            onRequestCreateCreditCard = {
                showQuickAdd = false
                editingSharedCreditCard = null
                showSharedCreditCardSheet = true
                AppTelemetry.logEvent("card_editor_opened", mapOf("mode" to "new", "source" to "quick_add_empty"))
            },
            onSubmit = { editingId, type, amount, accId, targetId, catId, date, note ->
                if (editingId != null) {
                    viewModel.updateTransaction(editingId, type, amount, accId, targetId, catId, date, note)
                } else {
                    viewModel.recordTransaction(type, amount, accId, targetId, catId, date, note)
                }
                showQuickAdd = false
            }
        )
    }

    if (showAccountDialog) {
        AccountEditorDialog(
            existingAccount = editingAccount,
            preselectedBank = preselectedBank,
            onSwitchToCreditCard = if (editingAccount == null) {
                {
                    showAccountDialog = false
                    editingSharedCreditCard = null
                    showSharedCreditCardSheet = true
                }
            } else {
                null
            },
            onDismiss = { showAccountDialog = false },
            onSave = { name, bank, type, balanceKopecks, colorHex ->
                val existing = editingAccount
                if (existing == null) {
                    viewModel.addAccount(name, bank, type, balanceKopecks, colorHex)
                } else {
                    viewModel.updateAccount(
                        existing.copy(
                            name = name,
                            bankName = bank,
                            type = type,
                            balanceKopecks = balanceKopecks,
                            colorHex = colorHex
                        )
                    )
                }
                showAccountDialog = false
            }
        )
    }

    if (showSharedCreditCardSheet) {
        CreditCardEditorSheet(
            existingCard = editingSharedCreditCard,
            onDismiss = { showSharedCreditCardSheet = false },
            onDelete = { id ->
                viewModel.deleteCreditCard(id)
                showSharedCreditCardSheet = false
            },
            onSave = { id, bank, name, limit, debt, mode, graceDays, stmtDay, payWindow, graceStart, minDay, minBps, reminders, colorHex ->
                viewModel.saveCreditCard(
                    id, bank, name, limit, debt, mode, graceDays, stmtDay, payWindow, graceStart, minDay, minBps, reminders, colorHex
                )
                showSharedCreditCardSheet = false
            }
        )
    }

    if (showUpdatePromptDialog) {
        InAppUpdateDialog(
            updateState = updateState,
            onStartInAppUpdate = { update -> viewModel.startInAppUpdate(context, update) },
            onCancelInAppUpdate = viewModel::cancelInAppUpdate,
            onOpenSettingsForBackup = {
                viewModel.dismissUpdatePromptDialog()
                selectTab(MainTab.ACCOUNTS, source = "update_signature_backup")
            },
            onDismiss = viewModel::dismissUpdatePromptDialog,
            onShowLocalMessage = { message ->
                scope.launch {
                    snackbarHostState.showSnackbar(message)
                }
            }
        )
    }
}
