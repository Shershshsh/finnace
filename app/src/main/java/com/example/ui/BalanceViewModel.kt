package com.example.ui

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.backup.BackupCodec
import com.example.data.backup.BackupSnapshot
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.AppPreferences
import com.example.data.local.CategoryEntity
import com.example.data.local.CreditCardEntity
import com.example.data.local.DepositEntity
import com.example.data.local.PreferencesStore
import com.example.data.local.SavingsMovementEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.data.repository.FinanceRepository
import com.example.domain.CalendarDate
import com.example.domain.CarouselAnalyticsCalculator
import com.example.domain.CarouselAnalyticsSnapshot
import com.example.domain.CreditCardStatus
import com.example.domain.DepositCalculation
import com.example.domain.DepositCalculator
import com.example.domain.DepositProductType
import com.example.domain.GraceMode
import com.example.domain.GracePeriodCalculator
import com.example.domain.GraceUrgency
import com.example.domain.PaymentScheduleEvent
import com.example.domain.UsageRankedCollections
import com.example.domain.UsageRanker
import com.example.telemetry.AppTelemetry
import com.example.updater.ApkCompatibilityResult
import com.example.updater.AppUpdateState
import com.example.updater.GitHubReleaseChecker
import com.example.updater.InAppApkUpdater
import com.example.updater.InstallStatusEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

enum class AnalyticsPeriod(val labelRu: String) {
    WEEK("Неделя"),
    MONTH("Месяц"),
    QUARTER("Квартал"),
    YEAR("Год")
}

data class CategoryBreakdown(
    val category: CategoryEntity?,
    val title: String,
    val iconKey: String,
    val colorHex: Long,
    val amountKopecks: Long,
    val sharePercent: Float,
    val transactionCount: Int
)

data class AccountBreakdown(
    val account: AccountEntity?,
    val title: String,
    val bankName: String,
    val colorHex: Long,
    val amountKopecks: Long,
    val sharePercent: Float
)

data class PeriodBarPoint(
    val label: String,
    val incomeKopecks: Long,
    val expenseKopecks: Long
)

data class AnalyticsSnapshot(
    val period: AnalyticsPeriod,
    val periodLabel: String,
    val startDate: CalendarDate,
    val endDate: CalendarDate,
    val totalIncomeKopecks: Long,
    val totalExpenseKopecks: Long,
    val netDeltaKopecks: Long,
    val savingsRatePercent: Int,
    val expenseByCategory: List<CategoryBreakdown>,
    val incomeByCategory: List<CategoryBreakdown>,
    val expenseByAccount: List<AccountBreakdown>,
    val barSeries: List<PeriodBarPoint>,
    val periodTransactions: List<TransactionEntity>
)

data class QuickAddPrefill(
    val editingTransactionId: Long? = null,
    val type: String = TransactionType.EXPENSE,
    val sourceAccountId: Long? = null,
    val targetAccountId: Long? = null,
    val categoryId: Long? = null,
    val amountKopecks: Long? = null,
    val date: CalendarDate? = null,
    val note: String = ""
)

data class BalanceUiState(
    val isLoading: Boolean = true,
    val today: CalendarDate = CalendarDate.today(),
    val activeAccounts: List<AccountEntity> = emptyList(),
    val allAccounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val creditCards: List<CreditCardStatus> = emptyList(),
    val deposits: List<DepositCalculation> = emptyList(),
    val scheduleEvents: List<PaymentScheduleEvent> = emptyList(),
    val preferences: AppPreferences = AppPreferences(),
    val ownFundsKopecks: Long = 0L,
    val totalDepositsKopecks: Long = 0L,
    val projectedDepositProfitKopecks: Long = 0L,
    val totalCreditLimitKopecks: Long = 0L,
    val totalCreditDebtKopecks: Long = 0L,
    val netWorthKopecks: Long = 0L,
    val thisMonthIncomeKopecks: Long = 0L,
    val thisMonthExpenseKopecks: Long = 0L,
    val analyticsPeriod: AnalyticsPeriod = AnalyticsPeriod.MONTH,
    val analyticsOffset: Int = 0,
    val maxAnalyticsOffset: Int = 0,
    val analytics: AnalyticsSnapshot? = null,
    val carouselAnalytics: CarouselAnalyticsSnapshot? = null,
    val usageRanked: UsageRankedCollections = UsageRankedCollections(),
    val effectiveGithubRepo: String = ""
)

data class UiMessage(
    val text: String,
    val undoTransactionId: Long? = null
)

class BalanceViewModel(
    private val repository: FinanceRepository
) : ViewModel() {

    private val analyticsPeriodFlow = MutableStateFlow(AnalyticsPeriod.MONTH)
    private val analyticsOffsetFlow = MutableStateFlow(0)
    private val todayFlow = MutableStateFlow(CalendarDate.today())
    private val initialSnapshotLogged = AtomicBoolean(false)

    private val _messages = MutableSharedFlow<UiMessage>()
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    private val _updateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val updateState: StateFlow<AppUpdateState> = _updateState.asStateFlow()
    private val _showUpdatePromptDialog = MutableStateFlow(false)
    val showUpdatePromptDialog: StateFlow<Boolean> = _showUpdatePromptDialog.asStateFlow()
    private val startupUpdateChecked = AtomicBoolean(false)
    private var activeUpdateJob: Job? = null
    private var lastUpdateCandidate: AppUpdateState.UpdateAvailable? = null

    init {
        safeLaunch("init_repository") {
            repository.ensureInitialized()
        }
        viewModelScope.launch {
            InAppApkUpdater.installEvents.collect { event ->
                when (event) {
                    is InstallStatusEvent.PendingUserAction -> Unit
                    InstallStatusEvent.Succeeded -> {
                        val candidate = lastUpdateCandidate
                        _showUpdatePromptDialog.value = false
                        _updateState.value = AppUpdateState.UpToDate(
                            currentVersion = candidate?.latestVersion ?: BuildConfig.VERSION_NAME,
                            latestVersion = candidate?.latestVersion ?: BuildConfig.VERSION_NAME
                        )
                        _messages.emit(UiMessage("Обновление установлено"))
                    }
                    is InstallStatusEvent.Failed -> {
                        _updateState.value = AppUpdateState.Error(
                            message = event.userMessage,
                            retryUpdate = lastUpdateCandidate
                        )
                    }
                }
            }
        }
    }

    private fun safeLaunch(action: String, block: suspend () -> Unit) {
        val handler = CoroutineExceptionHandler { _, throwable ->
            AppTelemetry.logError("vm_$action", "Unhandled coroutine error in $action", throwable)
            viewModelScope.launch {
                _messages.emit(UiMessage("Произошла ошибка. Попробуйте ещё раз"))
            }
        }
        viewModelScope.launch(handler) {
            block()
        }
    }

    fun refreshToday() {
        val previous = todayFlow.value
        val now = CalendarDate.today()
        if (previous != now) {
            todayFlow.value = now
            AppTelemetry.logEvent(
                name = "app_midnight_date_rollover",
                params = mapOf(
                    "previous_date" to previous.formatNumeric(),
                    "new_date" to now.formatNumeric()
                )
            )
        }
    }

    private val coreDataFlow = combine(
        repository.activeAccounts,
        repository.allAccounts,
        repository.categories,
        repository.transactions,
        repository.creditCards
    ) { activeAcc, allAcc, cats, txs, cards ->
        CoreBundle(activeAcc, allAcc, cats, txs, cards)
    }

    private val depositsAndMovementsFlow = combine(
        repository.deposits,
        repository.savingsMovements
    ) { deps, movements ->
        deps to movements
    }

    private val secondaryDataFlow = combine(
        depositsAndMovementsFlow,
        repository.preferences,
        analyticsPeriodFlow,
        analyticsOffsetFlow,
        todayFlow
    ) { (deps, movements), prefs, period, offset, today ->
        SecondaryBundle(deps, movements, prefs, period, offset, today)
    }

    val uiState: StateFlow<BalanceUiState> = combine(
        coreDataFlow,
        secondaryDataFlow
    ) { core, sec ->
        val today = sec.today
        val movementsByDepositId = sec.savingsMovements.groupBy { it.depositId }
        val cardStatuses = core.cards.map { GracePeriodCalculator.calculateCardStatus(it, today) }
        val depositCalcs = sec.deposits.map { dep ->
            DepositCalculator.calculate(dep, today, movementsByDepositId[dep.id].orEmpty())
        }
        val schedule = GracePeriodCalculator.buildSchedule(
            cards = core.cards,
            deposits = sec.deposits,
            today = today,
            horizonDays = 90,
            movementsByDepositId = movementsByDepositId
        )

        val ownFunds = core.activeAccounts
            .filter { it.type != AccountType.CREDIT }
            .sumOf { it.balanceKopecks }
        val activeDeposits = depositCalcs.filter { !it.deposit.isClosed }
        val totalDeposits = activeDeposits.sumOf { it.deposit.principalKopecks }
        val projectedProfit = activeDeposits.sumOf { it.projectedProfitKopecks }
        val totalLimit = core.cards.sumOf { it.creditLimitKopecks }
        val totalDebt = core.cards.sumOf { it.currentDebtKopecks }
        val netWorth = ownFunds + totalDeposits - totalDebt

        val monthAnchor = CalendarDate(today.year, today.month, 1)
        val monthStart = monthAnchor.toStartOfDayLocalMillis()
        val nextMonthStart = monthAnchor.plusMonths(1).toStartOfDayLocalMillis()
        var monthInc = 0L
        var monthExp = 0L
        for (tx in core.transactions) {
            if (tx.timestampMillis in monthStart until nextMonthStart) {
                when (tx.type) {
                    TransactionType.INCOME -> monthInc += tx.amountKopecks
                    TransactionType.EXPENSE -> monthExp += tx.amountKopecks
                }
            }
        }

        val maxOffset = computeMaxAnalyticsOffset(sec.period, core.transactions, today)
        val effectiveOffset = sec.offset.coerceAtMost(maxOffset)
        val analytics = computeAnalytics(
            period = sec.period,
            offset = effectiveOffset,
            transactions = core.transactions,
            categories = core.categories,
            accounts = core.allAccounts,
            today = today
        )
        val carouselAnalytics = CarouselAnalyticsCalculator.calculate(
            cards = core.cards,
            deposits = sec.deposits,
            movementsByDepositId = movementsByDepositId,
            today = today
        )
        val usageRanked = UsageRanker.rank(
            activeAccounts = core.activeAccounts,
            categories = core.categories,
            transactions = core.transactions,
            today = today
        )

        val overdueCards = cardStatuses.count { it.urgency == GraceUrgency.OVERDUE }
        AppTelemetry.updateEnvironment(
            mapOf(
                "today_date" to today.formatNumeric(),
                "accounts_count" to core.activeAccounts.size.toString(),
                "cards_count" to core.cards.size.toString(),
                "overdue_cards_count" to overdueCards.toString(),
                "deposits_count" to activeDeposits.size.toString(),
                "tx_count" to core.transactions.size.toString(),
                "own_funds_rub" to AppTelemetry.formatRubles(ownFunds).toString(),
                "total_debt_rub" to AppTelemetry.formatRubles(totalDebt).toString()
            )
        )
        if (initialSnapshotLogged.compareAndSet(false, true)) {
            AppTelemetry.logEvent(
                name = "app_state_snapshot",
                params = mapOf(
                    "today" to today.formatNumeric(),
                    "active_accounts" to core.activeAccounts.size,
                    "archived_accounts" to (core.allAccounts.size - core.activeAccounts.size),
                    "credit_cards" to core.cards.size,
                    "overdue_cards" to overdueCards,
                    "active_deposits" to activeDeposits.size,
                    "transactions" to core.transactions.size,
                    "own_funds_rub" to AppTelemetry.formatRubles(ownFunds),
                    "total_deposits_rub" to AppTelemetry.formatRubles(totalDeposits),
                    "total_debt_rub" to AppTelemetry.formatRubles(totalDebt),
                    "net_worth_rub" to AppTelemetry.formatRubles(netWorth),
                    "schedule_events" to schedule.size
                )
            )
        }

        BalanceUiState(
            isLoading = false,
            today = today,
            activeAccounts = core.activeAccounts,
            allAccounts = core.allAccounts,
            categories = core.categories,
            transactions = core.transactions,
            creditCards = cardStatuses,
            deposits = depositCalcs,
            scheduleEvents = schedule,
            preferences = sec.prefs,
            ownFundsKopecks = ownFunds,
            totalDepositsKopecks = totalDeposits,
            projectedDepositProfitKopecks = projectedProfit,
            totalCreditLimitKopecks = totalLimit,
            totalCreditDebtKopecks = totalDebt,
            netWorthKopecks = netWorth,
            thisMonthIncomeKopecks = monthInc,
            thisMonthExpenseKopecks = monthExp,
            analyticsPeriod = sec.period,
            analyticsOffset = effectiveOffset,
            maxAnalyticsOffset = maxOffset,
            analytics = analytics,
            carouselAnalytics = carouselAnalytics,
            usageRanked = usageRanked,
            effectiveGithubRepo = resolveGithubRepo(sec.prefs)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BalanceUiState()
    )

    fun setAnalyticsPeriod(period: AnalyticsPeriod) {
        analyticsPeriodFlow.value = period
        analyticsOffsetFlow.value = 0
        AppTelemetry.logEvent(
            name = "analytics_period_changed",
            params = mapOf("period" to period.name)
        )
    }

    fun shiftAnalyticsPeriod(delta: Int) {
        val maxOffset = uiState.value.maxAnalyticsOffset
        val next = (analyticsOffsetFlow.value + delta).coerceAtMost(maxOffset)
        analyticsOffsetFlow.value = next
        AppTelemetry.logEvent(
            name = "analytics_period_shifted",
            params = mapOf(
                "period" to analyticsPeriodFlow.value.name,
                "delta" to delta,
                "new_offset" to next,
                "max_offset" to maxOffset
            )
        )
    }

    fun addAccount(
        name: String,
        bankName: String,
        type: String,
        initialBalanceKopecks: Long,
        colorHex: Long
    ) {
        safeLaunch("add_account") {
            repository.addAccount(name, bankName, type, initialBalanceKopecks, colorHex)
            _messages.emit(UiMessage("Счёт «$name» добавлен"))
        }
    }

    fun updateAccount(account: AccountEntity) {
        safeLaunch("update_account") {
            repository.updateAccount(account)
            _messages.emit(UiMessage("Счёт обновлён"))
        }
    }

    fun archiveAccount(accountId: Long, archived: Boolean) {
        safeLaunch("archive_account") {
            val ok = repository.archiveAccount(accountId, archived)
            if (ok) {
                _messages.emit(UiMessage(if (archived) "Счёт перенесён в архив" else "Счёт восстановлен"))
            } else {
                _messages.emit(UiMessage("Удалённую кредитку нужно добавить заново в карусели"))
            }
        }
    }

    fun addCustomCategory(name: String, type: String, iconKey: String, colorHex: Long) {
        safeLaunch("add_category") {
            repository.addCustomCategory(name, type, iconKey, colorHex)
            _messages.emit(UiMessage("Категория «$name» создана"))
        }
    }

    fun deleteCustomCategory(categoryId: Long) {
        safeLaunch("delete_category") {
            repository.deleteCustomCategory(categoryId)
            _messages.emit(UiMessage("Категория удалена"))
        }
    }

    fun recordTransaction(
        type: String,
        amountKopecks: Long,
        accountId: Long,
        targetAccountId: Long?,
        categoryId: Long?,
        date: CalendarDate,
        note: String
    ) {
        safeLaunch("record_tx") {
            val today = CalendarDate.today()
            val timestamp = if (date == today) {
                System.currentTimeMillis()
            } else {
                date.toLocalMillisAtHour(12, 0)
            }
            val txId = repository.recordTransaction(
                type = type,
                amountKopecks = amountKopecks,
                accountId = accountId,
                targetAccountId = targetAccountId,
                categoryId = categoryId,
                timestampMillis = timestamp,
                note = note
            )
            val label = when (type) {
                TransactionType.INCOME -> "Доход записан"
                TransactionType.TRANSFER -> "Перевод выполнен"
                else -> "Расход записан"
            }
            _messages.emit(UiMessage(text = label, undoTransactionId = txId))
        }
    }

    fun updateTransaction(
        transactionId: Long,
        type: String,
        amountKopecks: Long,
        accountId: Long,
        targetAccountId: Long?,
        categoryId: Long?,
        date: CalendarDate,
        note: String
    ) {
        safeLaunch("update_tx") {
            val today = CalendarDate.today()
            val timestamp = if (date == today) {
                System.currentTimeMillis()
            } else {
                date.toLocalMillisAtHour(12, 0)
            }
            val ok = repository.updateTransaction(
                transactionId = transactionId,
                type = type,
                amountKopecks = amountKopecks,
                accountId = accountId,
                targetAccountId = targetAccountId,
                categoryId = categoryId,
                timestampMillis = timestamp,
                note = note
            )
            if (ok) {
                _messages.emit(UiMessage("Операция обновлена, баланс пересчитан"))
            }
        }
    }

    fun deleteTransaction(transactionId: Long, source: String = "dialog") {
        safeLaunch("delete_tx") {
            repository.deleteTransaction(transactionId, source = source)
            _messages.emit(UiMessage("Операция отменена, баланс пересчитан"))
        }
    }

    fun saveCreditCard(
        existingCardId: Long?,
        bankName: String,
        cardName: String,
        creditLimitKopecks: Long,
        currentDebtKopecks: Long,
        graceMode: GraceMode,
        graceDays: Int,
        statementDay: Int,
        paymentPeriodDays: Int,
        graceStartEpochDay: Long?,
        minPaymentDay: Int,
        minPaymentPercentBps: Int,
        remindersEnabled: Boolean,
        colorHex: Long
    ) {
        safeLaunch("save_credit_card") {
            repository.saveCreditCard(
                existingCardId = existingCardId,
                bankName = bankName,
                cardName = cardName,
                creditLimitKopecks = creditLimitKopecks,
                currentDebtKopecks = currentDebtKopecks,
                graceMode = graceMode,
                graceDays = graceDays,
                statementDay = statementDay,
                paymentPeriodDays = paymentPeriodDays,
                graceStartEpochDay = graceStartEpochDay,
                minPaymentDay = minPaymentDay,
                minPaymentPercentBps = minPaymentPercentBps,
                remindersEnabled = remindersEnabled,
                colorHex = colorHex
            )
            _messages.emit(UiMessage(if (existingCardId == null) "Кредитная карта добавлена" else "Условия карты сохранены"))
        }
    }

    fun markMinPaymentMade(cardId: Long) {
        safeLaunch("mark_min_payment") {
            repository.markMinPaymentMade(cardId)
            _messages.emit(UiMessage("Минимальный платёж отмечен"))
        }
    }

    fun deleteCreditCard(cardId: Long) {
        safeLaunch("delete_credit_card") {
            repository.deleteCreditCard(cardId)
            _messages.emit(UiMessage("Карта удалена из карусели"))
        }
    }

    fun saveDeposit(deposit: DepositEntity) {
        safeLaunch("save_deposit") {
            repository.saveDeposit(deposit)
            val isSavings = DepositProductType.fromKey(deposit.productType).isSavings
            val msg = when {
                deposit.id == 0L && isSavings -> "Накопительный счёт добавлен"
                deposit.id == 0L -> "Вклад добавлен, напоминания настроены"
                isSavings -> "Накопительный счёт обновлён"
                else -> "Вклад обновлён"
            }
            _messages.emit(UiMessage(msg))
        }
    }

    fun addSavingsMovement(
        depositId: Long,
        amountDeltaKopecks: Long,
        epochDay: Long,
        note: String
    ) {
        safeLaunch("add_savings_movement") {
            val ok = repository.addSavingsMovement(depositId, amountDeltaKopecks, epochDay, note)
            if (ok) {
                val msg = if (amountDeltaKopecks > 0L) "Счёт пополнен" else "Снятие записано"
                _messages.emit(UiMessage(msg))
            } else {
                _messages.emit(UiMessage("Недостаточно средств на счёте"))
            }
        }
    }

    fun deleteSavingsMovement(movementId: Long) {
        safeLaunch("delete_savings_movement") {
            if (repository.deleteSavingsMovement(movementId)) {
                _messages.emit(UiMessage("Операция по счёту отменена"))
            }
        }
    }

    fun toggleDepositClosed(depositId: Long, closed: Boolean) {
        safeLaunch("toggle_deposit_closed") {
            repository.toggleDepositClosed(depositId, closed)
            _messages.emit(UiMessage(if (closed) "Продукт отмечен как закрытый" else "Продукт снова активен"))
        }
    }

    fun deleteDeposit(depositId: Long) {
        safeLaunch("delete_deposit") {
            repository.deleteDeposit(depositId)
            _messages.emit(UiMessage("Запись удалена"))
        }
    }

    fun setCreditRemindersEnabled(enabled: Boolean) {
        safeLaunch("set_credit_reminders") {
            repository.setCreditRemindersEnabled(enabled)
        }
    }

    fun setDepositRemindersEnabled(enabled: Boolean) {
        safeLaunch("set_deposit_reminders") {
            repository.setDepositRemindersEnabled(enabled)
        }
    }

    private fun resolveGithubRepo(prefs: AppPreferences): String {
        val fromPrefs = PreferencesStore.normalizeGithubRepoSlug(prefs.githubRepoOverride)
        if (fromPrefs.isNotEmpty()) return fromPrefs
        val fromBuild = runCatching { BuildConfig.GITHUB_REPO }.getOrDefault("")
        return PreferencesStore.normalizeGithubRepoSlug(fromBuild)
    }

    private var cachedInstalledCertDigests: Set<String> = emptySet()

    fun checkForUpdates(
        silent: Boolean = false,
        installedCertDigests: Set<String> = emptySet()
    ) {
        if (installedCertDigests.isNotEmpty()) {
            cachedInstalledCertDigests = installedCertDigests
        }
        if (silent && !startupUpdateChecked.compareAndSet(false, true)) return
        val isRobolectric = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        if (silent && isRobolectric) return

        safeLaunch("check_updates") {
            val prefs = repository.preferences.first()
            val repo = resolveGithubRepo(prefs)
            if (repo.isEmpty()) {
                if (!silent) {
                    _updateState.value = AppUpdateState.NotConfigured
                }
                return@safeLaunch
            }
            if (!silent) {
                _updateState.value = AppUpdateState.Checking
            }
            val rawResult = GitHubReleaseChecker.checkLatestRelease(
                rawRepoSlug = repo,
                currentVersionName = BuildConfig.VERSION_NAME,
                trigger = if (silent) "app_launch" else "manual_settings"
            )
            val effectiveDigests = installedCertDigests.ifEmpty { cachedInstalledCertDigests }
            val result = if (rawResult is AppUpdateState.UpdateAvailable) {
                lastUpdateCandidate = rawResult
                val preCheck = InAppApkUpdater.evaluatePreDownloadSignature(
                    installedCertDigests = effectiveDigests,
                    releaseCertSha256 = rawResult.releaseCertSha256
                )
                if (preCheck is ApkCompatibilityResult.SignatureMismatch) {
                    AppTelemetry.logEvent(
                        name = "inapp_update_predownload_sig_mismatch",
                        params = mapOf(
                            "latest_version" to rawResult.latestVersion,
                            "release_variant" to (rawResult.signingVariant ?: "unknown")
                        ),
                        flushImmediately = true
                    )
                    AppUpdateState.SignatureMismatch(
                        update = rawResult,
                        installedFingerprintShort = preCheck.installedFingerprintShort,
                        apkFingerprintShort = preCheck.apkFingerprintShort,
                        apkFilePath = null,
                        releaseSigningVariant = rawResult.signingVariant,
                        isPreDownloadCheck = true
                    )
                } else {
                    rawResult
                }
            } else {
                rawResult
            }
            val isActionableUpdate = result is AppUpdateState.UpdateAvailable ||
                result is AppUpdateState.SignatureMismatch
            if (!silent || isActionableUpdate) {
                _updateState.value = result
            }
            if (silent && isActionableUpdate) {
                _showUpdatePromptDialog.value = true
            }
        }
    }

    fun dismissUpdatePromptDialog() {
        _showUpdatePromptDialog.value = false
    }

    fun startInAppUpdate(context: Context, update: AppUpdateState.UpdateAvailable) {
        if (!update.isDirectApk) {
            _updateState.value = AppUpdateState.Error(
                message = "В этом релизе GitHub не прикреплён APK-файл.",
                retryUpdate = update
            )
            return
        }
        lastUpdateCandidate = update
        activeUpdateJob?.cancel()
        val appContext = context.applicationContext

        activeUpdateJob = viewModelScope.launch {
            _updateState.value = AppUpdateState.Downloading(
                update = update,
                bytesDownloaded = 0L,
                totalBytes = update.apkSizeBytes
            )
            try {
                val downloadResult = InAppApkUpdater.downloadApk(
                    context = appContext,
                    downloadUrl = update.downloadUrl,
                    expectedSizeBytes = update.apkSizeBytes,
                    onProgress = { downloaded, total ->
                        _updateState.value = AppUpdateState.Downloading(
                            update = update,
                            bytesDownloaded = downloaded,
                            totalBytes = total
                        )
                    }
                )
                val apkFile = downloadResult.getOrElse { err ->
                    _updateState.value = AppUpdateState.Error(
                        message = err.message ?: "Не удалось скачать APK обновления",
                        retryUpdate = update
                    )
                    return@launch
                }

                verifyAndLaunchInstall(appContext, update, apkFile)
            } catch (ce: CancellationException) {
                _updateState.value = update
                throw ce
            } catch (err: Exception) {
                AppTelemetry.logError("inapp_update_flow", "Unexpected error in startInAppUpdate", err)
                _updateState.value = AppUpdateState.Error(
                    message = err.message ?: "Ошибка обновления",
                    retryUpdate = update
                )
            }
        }
    }

    fun cancelInAppUpdate() {
        activeUpdateJob?.cancel()
        activeUpdateJob = null
        val candidate = lastUpdateCandidate
        if (candidate != null) {
            _updateState.value = candidate
        }
    }

    fun resumePendingInstallIfPermitted(context: Context) {
        val current = _updateState.value as? AppUpdateState.PermissionRequired ?: return
        val appContext = context.applicationContext
        if (!InAppApkUpdater.canRequestPackageInstalls(appContext)) return
        val apkPath = current.apkFilePath ?: return
        val apkFile = File(apkPath)
        if (!apkFile.isFile) {
            startInAppUpdate(appContext, current.update)
            return
        }
        activeUpdateJob?.cancel()
        activeUpdateJob = viewModelScope.launch {
            commitInstallSession(appContext, current.update, apkFile)
        }
    }

    private suspend fun verifyAndLaunchInstall(
        appContext: Context,
        update: AppUpdateState.UpdateAvailable,
        apkFile: File
    ) {
        _updateState.value = AppUpdateState.Verifying(update)
        when (val check = InAppApkUpdater.verifyDownloadedApk(appContext, apkFile)) {
            is ApkCompatibilityResult.Compatible -> {
                if (!InAppApkUpdater.canRequestPackageInstalls(appContext)) {
                    _updateState.value = AppUpdateState.PermissionRequired(
                        update = update,
                        apkFilePath = apkFile.absolutePath
                    )
                    return
                }
                commitInstallSession(appContext, update, apkFile)
            }
            is ApkCompatibilityResult.SignatureMismatch -> {
                _updateState.value = AppUpdateState.SignatureMismatch(
                    update = update,
                    installedFingerprintShort = check.installedFingerprintShort,
                    apkFingerprintShort = check.apkFingerprintShort,
                    apkFilePath = apkFile.absolutePath
                )
            }
            is ApkCompatibilityResult.VersionDowngrade -> {
                apkFile.delete()
                _updateState.value = AppUpdateState.VersionDowngrade(
                    update = update,
                    installedVersionCode = check.installedVersionCode,
                    apkVersionCode = check.apkVersionCode
                )
            }
            is ApkCompatibilityResult.WrongPackage -> {
                apkFile.delete()
                _updateState.value = AppUpdateState.Error(
                    message = "APK в релизе относится к другому пакету (${check.actualPackage}).",
                    retryUpdate = update
                )
            }
            is ApkCompatibilityResult.InvalidApk -> {
                apkFile.delete()
                _updateState.value = AppUpdateState.Error(
                    message = check.reason,
                    retryUpdate = update
                )
            }
        }
    }

    private suspend fun commitInstallSession(
        appContext: Context,
        update: AppUpdateState.UpdateAvailable,
        apkFile: File
    ) {
        _updateState.value = AppUpdateState.Installing(
            update = update,
            apkFilePath = apkFile.absolutePath
        )
        val sessionResult = InAppApkUpdater.startPackageInstallerSession(appContext, apkFile)
        sessionResult.onFailure { err ->
            // Fallback to system FileProvider installer Intent if PackageInstaller session fails
            runCatching {
                appContext.startActivity(InAppApkUpdater.createViewApkIntent(appContext, apkFile))
            }.onFailure { fallbackErr ->
                AppTelemetry.logError("inapp_update_fallback", "Both PackageInstaller and FileProvider install failed", fallbackErr)
                _updateState.value = AppUpdateState.Error(
                    message = err.message ?: "Не удалось запустить системный установщик Android",
                    retryUpdate = update
                )
            }
        }
    }

    fun saveGithubRepo(repoSlug: String) {
        safeLaunch("save_github_repo") {
            val normalized = PreferencesStore.normalizeGithubRepoSlug(repoSlug)
            repository.setGithubRepoOverride(normalized)
            if (normalized.isNotEmpty()) {
                _messages.emit(UiMessage("Репозиторий $normalized сохранён"))
                checkForUpdates(silent = false)
            } else {
                _updateState.value = AppUpdateState.Idle
                _messages.emit(UiMessage("Репозиторий обновлений очищен"))
            }
        }
    }

    fun exportBackupToUri(contentResolver: ContentResolver, uri: Uri) {
        safeLaunch("export_backup") {
            val json = repository.exportBackupJson()
            withContext(Dispatchers.IO) {
                contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(json.toByteArray(Charsets.UTF_8))
                    stream.flush()
                } ?: error("Не удалось открыть файл для записи")
            }
            _messages.emit(UiMessage("Резервная копия сохранена"))
        }
    }

    fun readBackupPreviewFromUri(
        contentResolver: ContentResolver,
        uri: Uri,
        onLoaded: (Result<BackupSnapshot>) -> Unit
    ) {
        safeLaunch("read_backup_preview") {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        ?: error("Не удалось прочитать выбранный файл")
                    BackupCodec.decode(raw).getOrThrow()
                }
            }
            onLoaded(result)
        }
    }

    fun restoreBackupSnapshot(snapshot: BackupSnapshot) {
        safeLaunch("restore_backup") {
            repository.restoreBackupSnapshot(snapshot)
            _messages.emit(
                UiMessage("Данные восстановлены: ${snapshot.accounts.size} сч., ${snapshot.transactions.size} оп.")
            )
        }
    }

    internal fun computeMaxAnalyticsOffset(
        period: AnalyticsPeriod,
        transactions: List<TransactionEntity>,
        today: CalendarDate
    ): Int {
        val latestTxMillis = transactions.maxOfOrNull { it.timestampMillis } ?: return 0
        val latestDate = CalendarDate.fromEpochMillis(latestTxMillis)
        if (latestDate <= today) return 0
        return when (period) {
            AnalyticsPeriod.WEEK -> ((today.daysUntil(latestDate) + 6) / 7).coerceIn(0, 52)
            AnalyticsPeriod.MONTH -> {
                val monthDiff = (latestDate.year - today.year) * 12 + (latestDate.month - today.month)
                monthDiff.coerceIn(0, 24)
            }
            AnalyticsPeriod.QUARTER -> {
                val monthDiff = (latestDate.year - today.year) * 12 + (latestDate.month - today.month)
                ((monthDiff + 2) / 3).coerceIn(0, 12)
            }
            AnalyticsPeriod.YEAR -> (latestDate.year - today.year).coerceIn(0, 5)
        }
    }

    private fun computeAnalytics(
        period: AnalyticsPeriod,
        offset: Int,
        transactions: List<TransactionEntity>,
        categories: List<CategoryEntity>,
        accounts: List<AccountEntity>,
        today: CalendarDate
    ): AnalyticsSnapshot {
        val (startDate, endDate, label) = when (period) {
            AnalyticsPeriod.WEEK -> {
                val end = today.plusDays(offset * 7)
                val start = end.plusDays(-6)
                Triple(start, end, "${start.formatShortRu()} — ${end.formatShortRu()}")
            }
            AnalyticsPeriod.MONTH -> {
                val anchor = CalendarDate(today.year, today.month, 1).plusMonths(offset)
                val end = CalendarDate(
                    anchor.year,
                    anchor.month,
                    CalendarDate.daysInMonth(anchor.year, anchor.month)
                )
                Triple(anchor, end, anchor.formatMonthYearRu())
            }
            AnalyticsPeriod.QUARTER -> {
                val endAnchor = CalendarDate(today.year, today.month, 1).plusMonths(offset * 3)
                val startAnchor = endAnchor.plusMonths(-2)
                val end = CalendarDate(
                    endAnchor.year,
                    endAnchor.month,
                    CalendarDate.daysInMonth(endAnchor.year, endAnchor.month)
                )
                Triple(startAnchor, end, "${startAnchor.formatShortRu()} — ${end.formatShortRu()}")
            }
            AnalyticsPeriod.YEAR -> {
                val targetYear = today.year + offset
                val start = CalendarDate(targetYear, 1, 1)
                val end = CalendarDate(targetYear, 12, 31)
                Triple(start, end, "$targetYear год")
            }
        }

        val startMillis = startDate.toStartOfDayLocalMillis()
        val endExclusiveMillis = endDate.plusDays(1).toStartOfDayLocalMillis()

        val filtered = transactions.filter { tx ->
            tx.timestampMillis in startMillis until endExclusiveMillis
        }

        val catMap = categories.associateBy { it.id }
        val accMap = accounts.associateBy { it.id }

        val expenses = filtered.filter { it.type == TransactionType.EXPENSE }
        val incomes = filtered.filter { it.type == TransactionType.INCOME }
        val totalExp = expenses.sumOf { it.amountKopecks }
        val totalInc = incomes.sumOf { it.amountKopecks }
        val netDelta = totalInc - totalExp
        val savingsRate = if (totalInc > 0L) {
            kotlin.math.round((netDelta.toDouble() * 100.0) / totalInc.toDouble()).toInt().coerceIn(-999, 100)
        } else {
            0
        }

        val expByCat = buildCategoryBreakdown(expenses, totalExp, catMap)
        val incByCat = buildCategoryBreakdown(incomes, totalInc, catMap)

        val expByAcc = expenses
            .groupBy { it.accountId }
            .map { (accId, txs) ->
                val sum = txs.sumOf { it.amountKopecks }
                val acc = accMap[accId]
                AccountBreakdown(
                    account = acc,
                    title = acc?.name ?: "Удалённый счёт",
                    bankName = acc?.bankName ?: "",
                    colorHex = acc?.colorHex ?: 0xFF64748BL,
                    amountKopecks = sum,
                    sharePercent = if (totalExp > 0L) (sum.toFloat() / totalExp.toFloat()) * 100f else 0f
                )
            }
            .sortedByDescending { it.amountKopecks }

        val bars = buildBarSeries(period, startDate, endDate, filtered)

        return AnalyticsSnapshot(
            period = period,
            periodLabel = label,
            startDate = startDate,
            endDate = endDate,
            totalIncomeKopecks = totalInc,
            totalExpenseKopecks = totalExp,
            netDeltaKopecks = netDelta,
            savingsRatePercent = savingsRate,
            expenseByCategory = expByCat,
            incomeByCategory = incByCat,
            expenseByAccount = expByAcc,
            barSeries = bars,
            periodTransactions = filtered
        )
    }

    private fun buildCategoryBreakdown(
        txs: List<TransactionEntity>,
        total: Long,
        catMap: Map<Long, CategoryEntity>
    ): List<CategoryBreakdown> {
        return txs
            .groupBy { tx -> tx.categoryId?.let { id -> catMap[id]?.id } }
            .map { (resolvedCatId, list) ->
                val sum = list.sumOf { it.amountKopecks }
                val cat = resolvedCatId?.let { catMap[it] }
                CategoryBreakdown(
                    category = cat,
                    title = cat?.name ?: "Без категории",
                    iconKey = cat?.iconKey ?: "category",
                    colorHex = cat?.colorHex ?: 0xFF64748BL,
                    amountKopecks = sum,
                    sharePercent = if (total > 0L) (sum.toFloat() / total.toFloat()) * 100f else 0f,
                    transactionCount = list.size
                )
            }
            .sortedByDescending { it.amountKopecks }
    }

    private fun buildBarSeries(
        period: AnalyticsPeriod,
        startDate: CalendarDate,
        endDate: CalendarDate,
        txs: List<TransactionEntity>
    ): List<PeriodBarPoint> {
        return when (period) {
            AnalyticsPeriod.WEEK -> {
                (0..6).map { offset ->
                    val d = startDate.plusDays(offset)
                    val s = d.toStartOfDayLocalMillis()
                    val e = d.plusDays(1).toStartOfDayLocalMillis()
                    val dayTxs = txs.filter { it.timestampMillis in s until e }
                    PeriodBarPoint(
                        label = "${d.day}",
                        incomeKopecks = dayTxs.filter { it.type == TransactionType.INCOME }.sumOf { it.amountKopecks },
                        expenseKopecks = dayTxs.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountKopecks }
                    )
                }
            }
            AnalyticsPeriod.MONTH -> {
                val buckets = mutableListOf<PeriodBarPoint>()
                var cursor = startDate
                var idx = 1
                while (cursor <= endDate && idx <= 5) {
                    val bucketEnd = minOf(cursor.plusDays(6), endDate)
                    val s = cursor.toStartOfDayLocalMillis()
                    val e = bucketEnd.plusDays(1).toStartOfDayLocalMillis()
                    val slice = txs.filter { it.timestampMillis in s until e }
                    buckets.add(
                        PeriodBarPoint(
                            label = "${cursor.day}–${bucketEnd.day}",
                            incomeKopecks = slice.filter { it.type == TransactionType.INCOME }.sumOf { it.amountKopecks },
                            expenseKopecks = slice.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountKopecks }
                        )
                    )
                    cursor = bucketEnd.plusDays(1)
                    idx++
                }
                buckets
            }
            AnalyticsPeriod.QUARTER -> {
                (0..2).map { mOff ->
                    val mStart = startDate.plusMonths(mOff)
                    val mEnd = CalendarDate(mStart.year, mStart.month, CalendarDate.daysInMonth(mStart.year, mStart.month))
                    val s = mStart.toStartOfDayLocalMillis()
                    val e = mEnd.plusDays(1).toStartOfDayLocalMillis()
                    val slice = txs.filter { it.timestampMillis in s until e }
                    PeriodBarPoint(
                        label = mStart.formatMonthYearRu().take(3),
                        incomeKopecks = slice.filter { it.type == TransactionType.INCOME }.sumOf { it.amountKopecks },
                        expenseKopecks = slice.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountKopecks }
                    )
                }
            }
            AnalyticsPeriod.YEAR -> {
                (1..12).map { month ->
                    val mStart = CalendarDate(startDate.year, month, 1)
                    val mEnd = CalendarDate(startDate.year, month, CalendarDate.daysInMonth(startDate.year, month))
                    val s = mStart.toStartOfDayLocalMillis()
                    val e = mEnd.plusDays(1).toStartOfDayLocalMillis()
                    val slice = txs.filter { it.timestampMillis in s until e }
                    PeriodBarPoint(
                        label = "%02d".format(month),
                        incomeKopecks = slice.filter { it.type == TransactionType.INCOME }.sumOf { it.amountKopecks },
                        expenseKopecks = slice.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountKopecks }
                    )
                }
            }
        }
    }

    private data class CoreBundle(
        val activeAccounts: List<AccountEntity>,
        val allAccounts: List<AccountEntity>,
        val categories: List<CategoryEntity>,
        val transactions: List<TransactionEntity>,
        val cards: List<CreditCardEntity>
    )

    private data class SecondaryBundle(
        val deposits: List<DepositEntity>,
        val savingsMovements: List<SavingsMovementEntity>,
        val prefs: AppPreferences,
        val period: AnalyticsPeriod,
        val offset: Int,
        val today: CalendarDate
    )

    class Factory(private val repository: FinanceRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BalanceViewModel(repository) as T
        }
    }
}
