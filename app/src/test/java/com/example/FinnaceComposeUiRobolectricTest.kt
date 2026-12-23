package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CategoryEntity
import com.example.data.local.CreditCardEntity
import com.example.data.local.DepositEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.CalendarDate
import com.example.domain.DepositCalculator
import com.example.domain.DepositProductType
import com.example.domain.GraceMode
import com.example.domain.GracePeriodCalculator
import com.example.telemetry.AppTelemetry
import com.example.telemetry.RecordingTelemetrySink
import com.example.ui.AnalyticsPeriod
import com.example.ui.AnalyticsSnapshot
import com.example.ui.BalanceUiState
import com.example.ui.CategoryBreakdown
import com.example.ui.QuickAddPrefill
import com.example.ui.components.DepositEditorSheet
import com.example.ui.components.QuickTransactionSheet
import com.example.ui.components.SavingsMovementDialog
import com.example.ui.screens.AccountsSettingsScreen
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.CarouselScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.theme.BalanceTheme
import com.example.updater.AppUpdateState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class FinnaceComposeUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var telemetrySink: RecordingTelemetrySink

    @Before
    fun setUp() {
        telemetrySink = RecordingTelemetrySink()
        AppTelemetry.setSinkForTesting(telemetrySink)
    }

    @After
    fun tearDown() {
        AppTelemetry.resetSink()
    }

    @Test
    fun quickTransactionSheet_keypadExpressionAndYesterdayDate_submitsExactAmount() {
        val today = CalendarDate(2026, 12, 21)
        val accounts = listOf(
            AccountEntity(
                id = 1L,
                name = "Сбер Дебет",
                bankName = "Сбер",
                type = AccountType.DEBIT,
                balanceKopecks = 5_000_000L,
                colorHex = 0xFF16A34AL
            )
        )
        val categories = listOf(
            CategoryEntity(
                id = 10L,
                name = "Продукты",
                type = TransactionType.EXPENSE,
                iconKey = "groceries",
                colorHex = 0xFF10B981L
            )
        )

        var submittedAmount = -1L
        var submittedDate: CalendarDate? = null

        composeRule.setContent {
            BalanceTheme {
                QuickTransactionSheet(
                    accounts = accounts,
                    categories = categories,
                    prefill = QuickAddPrefill(type = TransactionType.EXPENSE, sourceAccountId = 1L, categoryId = 10L),
                    today = today,
                    onDismiss = {},
                    onRequestCreateAccount = {},
                    onSubmit = { _, _, amount, _, _, _, date, _ ->
                        submittedAmount = amount
                        submittedDate = date
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Enter 1250+50 = 1300 ₽ via keypad
        listOf("1", "2", "5", "0", "+", "5", "0").forEach { key ->
            composeRule.onNodeWithTag("keypad_$key").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("tx_date_yesterday").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quick_add_submit_btn").performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals(130_000L, submittedAmount)
        assertEquals(CalendarDate(2026, 12, 20), submittedDate)
        assertTrue(
            telemetrySink.events.any {
                it.name == "tx_date_selected" &&
                    it.params["source"] == "yesterday" &&
                    it.params["date"] == "20.12.2026"
            }
        )
    }

    @Test
    fun quickTransactionSheet_zeroAmount_showsValidationHintAndDisablesSubmit() {
        val today = CalendarDate(2026, 12, 21)
        val accounts = listOf(
            AccountEntity(
                id = 1L,
                name = "Т-Банк",
                bankName = "Т-Банк",
                type = AccountType.DEBIT,
                balanceKopecks = 1_000_000L,
                colorHex = 0xFFF59E0BL
            )
        )
        composeRule.setContent {
            BalanceTheme {
                QuickTransactionSheet(
                    accounts = accounts,
                    categories = emptyList(),
                    prefill = QuickAddPrefill(type = TransactionType.EXPENSE, sourceAccountId = 1L),
                    today = today,
                    onDismiss = {},
                    onRequestCreateAccount = {},
                    onSubmit = { _, _, _, _, _, _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("keypad_0").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Сумма должна быть больше 0 ₽").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("quick_add_submit_btn").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun overviewScreen_transferSearchByTargetBank_andEditDialogTrigger() {
        val today = CalendarDate(2026, 12, 21)
        val sber = AccountEntity(
            id = 1L,
            name = "Сбер Дебет",
            bankName = "Сбер",
            type = AccountType.DEBIT,
            balanceKopecks = 100_000L,
            colorHex = 0xFF16A34AL
        )
        val tbank = AccountEntity(
            id = 2L,
            name = "Т-Банк Black",
            bankName = "Т-Банк",
            type = AccountType.DEBIT,
            balanceKopecks = 50_000L,
            colorHex = 0xFFF59E0BL
        )
        val transferTx = TransactionEntity(
            id = 10L,
            type = TransactionType.TRANSFER,
            amountKopecks = 50_000L,
            accountId = sber.id,
            targetAccountId = tbank.id,
            categoryId = null,
            timestampMillis = today.toLocalMillisAtHour(12),
            note = "Перевод себе"
        )
        val uiState = BalanceUiState(
            isLoading = false,
            today = today,
            activeAccounts = listOf(sber, tbank),
            allAccounts = listOf(sber, tbank),
            transactions = listOf(transferTx),
            ownFundsKopecks = 150_000L,
            totalCreditDebtKopecks = 500_000L,
            netWorthKopecks = -350_000L
        )

        var editedTxId: Long? = null

        composeRule.setContent {
            BalanceTheme {
                OverviewScreen(
                    uiState = uiState,
                    onQuickAddClick = {},
                    onAddAccountClick = {},
                    onOpenScheduleClick = {},
                    onEditTransaction = { editedTxId = it.id },
                    onDeleteTransaction = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Hero net worth renders negative balance
        composeRule.onNodeWithTag("hero_net_worth_text").assertIsDisplayed()

        // Search by target bank name ("Т-Банк") matches the transfer row
        composeRule.onNodeWithTag("overview_search_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("overview_search_input").performTextInput("Т-Банк")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tx_row_10").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Tap "Изменить" inside the detail dialog
        composeRule.onNodeWithTag("tx_edit_confirm_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(10L, editedTxId)
    }

    @Test
    fun carouselScreen_activeCreditCardInGrace_andSubTabSwitchLogsTelemetry() {
        val today = CalendarDate(2026, 12, 21)
        val card = CreditCardEntity(
            id = 1L,
            accountId = 5L,
            bankName = "ОТП Банк",
            cardName = "120 дней без %",
            creditLimitKopecks = 10_000_000L,
            currentDebtKopecks = 2_000_000L,
            graceMode = GraceMode.STATEMENT_BASED.storageKey,
            graceDays = 120,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = CalendarDate(2026, 12, 1).toEpochDay(),
            minPaymentDay = 20,
            minPaymentPercentBps = 300
        )
        val status = GracePeriodCalculator.calculateCardStatus(card, today)
        val uiState = BalanceUiState(
            isLoading = false,
            today = today,
            creditCards = listOf(status)
        )

        composeRule.setContent {
            BalanceTheme {
                CarouselScreen(
                    uiState = uiState,
                    onPayCreditCard = { _, _, _ -> },
                    onMarkMinPaymentMade = {},
                    onSaveCreditCard = { _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
                    onDeleteCreditCard = {},
                    onSaveDeposit = {},
                    onToggleDepositClosed = { _, _ -> },
                    onDeleteDeposit = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("credit_card_item_1").assertIsDisplayed()
        composeRule.onNodeWithText("В грейсе").assertIsDisplayed()
        composeRule.onNodeWithText("Просрочено").assertDoesNotExist()

        composeRule.onNodeWithTag("carousel_subtab_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("carousel_subtab_2").performClick()
        composeRule.waitForIdle()

        val subtabEvents = telemetrySink.events.filter { it.name == "carousel_subtab_selected" }
        assertEquals(2, subtabEvents.size)
        assertEquals("График", subtabEvents[0].params["label"])
        assertEquals("Вклады", subtabEvents[1].params["label"])
    }

    @Test
    fun analyticsScreen_futureOffsetEnabled_andDeletedCategoryDrillDownWorks() {
        val today = CalendarDate(2026, 12, 21)
        val acc = AccountEntity(
            id = 1L,
            name = "Озон",
            bankName = "Озон Банк",
            type = AccountType.DEBIT,
            balanceKopecks = 300_000L,
            colorHex = 0xFF2563EBL
        )
        // Transaction references deleted categoryId = 999L (not present in uiState.categories)
        val orphanCatTx = TransactionEntity(
            id = 77L,
            type = TransactionType.EXPENSE,
            amountKopecks = 85_000L,
            accountId = acc.id,
            targetAccountId = null,
            categoryId = 999L,
            timestampMillis = today.toLocalMillisAtHour(15),
            note = "Покупка без категории"
        )
        val snapshot = AnalyticsSnapshot(
            period = AnalyticsPeriod.MONTH,
            periodLabel = "Декабрь 2026",
            startDate = CalendarDate(2026, 12, 1),
            endDate = CalendarDate(2026, 12, 31),
            totalIncomeKopecks = 0L,
            totalExpenseKopecks = 85_000L,
            netDeltaKopecks = -85_000L,
            savingsRatePercent = 0,
            expenseByCategory = listOf(
                CategoryBreakdown(
                    category = null,
                    title = "Без категории",
                    iconKey = "category",
                    colorHex = 0xFF64748BL,
                    amountKopecks = 85_000L,
                    sharePercent = 100f,
                    transactionCount = 1
                )
            ),
            incomeByCategory = emptyList(),
            expenseByAccount = emptyList(),
            barSeries = emptyList(),
            periodTransactions = listOf(orphanCatTx)
        )
        val uiState = BalanceUiState(
            isLoading = false,
            today = today,
            activeAccounts = listOf(acc),
            allAccounts = listOf(acc),
            categories = emptyList(), // 999L deleted!
            transactions = listOf(orphanCatTx),
            analyticsPeriod = AnalyticsPeriod.MONTH,
            analyticsOffset = 0,
            maxAnalyticsOffset = 2,
            analytics = snapshot
        )

        var shiftedDelta = 0

        composeRule.setContent {
            BalanceTheme {
                AnalyticsScreen(
                    uiState = uiState,
                    onSelectPeriod = {},
                    onShiftPeriod = { shiftedDelta = it }
                )
            }
        }
        composeRule.waitForIdle()

        // Forward arrow is enabled because maxAnalyticsOffset = 2 > 0
        composeRule.onNodeWithTag("analytics_next_period").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals(1, shiftedDelta)

        // Clicking "Без категории" expands drill-down and reveals the deleted-category transaction note!
        composeRule.onNodeWithTag("analytics_cat_row_0").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Покупка без категории", substring = true).assertIsDisplayed()
        assertTrue(telemetrySink.events.any { it.name == "analytics_category_drilldown" })
    }

    @Test
    fun accountsSettingsScreen_showsUpdateAvailableAndBackupControls() {
        val uiState = BalanceUiState(
            isLoading = false,
            effectiveGithubRepo = "danil/finnace"
        )
        val updateAvailable = AppUpdateState.UpdateAvailable(
            currentVersion = "1.1.0",
            latestVersion = "1.2.0",
            releaseName = "finnace v1.2.0",
            releaseNotes = "Улучшенная кредитная карусель",
            downloadUrl = "https://github.com/danil/finnace/releases/download/v1.2.0/finnace-v1.2.0.apk",
            isDirectApk = true,
            apkSizeBytes = 15_000_000L,
            releasePageUrl = "https://github.com/danil/finnace/releases/tag/v1.2.0",
            publishedAt = "2026-12-22"
        )
        var checkClicked = false
        var startInAppClicked = false

        composeRule.setContent {
            BalanceTheme {
                AccountsSettingsScreen(
                    uiState = uiState,
                    onAddAccount = {},
                    onEditAccount = {},
                    onArchiveAccount = { _, _ -> },
                    onAddCategory = { _, _, _, _ -> },
                    onDeleteCategory = {},
                    onCreditRemindersToggle = {},
                    onDepositRemindersToggle = {},
                    onShowLocalMessage = {},
                    updateState = updateAvailable,
                    onCheckForUpdates = { checkClicked = true },
                    onStartInAppUpdate = { startInAppClicked = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("updates_backup_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_version_label").assertIsDisplayed()
        composeRule.onNodeWithTag("update_available_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("download_update_apk_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_export_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_import_btn").assertIsDisplayed()

        composeRule.onNodeWithTag("download_update_apk_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(startInAppClicked)

        composeRule.onNodeWithTag("check_updates_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(checkClicked)
    }

    @Test
    fun depositEditorSheet_showsProductTypesFirst_noOwnerField_no2YearPreset_andSavesSavingsMinBalance() {
        var saved: DepositEntity? = null
        composeRule.setContent {
            BalanceTheme {
                DepositEditorSheet(
                    existingDeposit = null,
                    onDismiss = {},
                    onSave = { saved = it }
                )
            }
        }
        composeRule.waitForIdle()

        // First question: 3 product-type choices exist
        composeRule.onNodeWithTag("product_type_DEPOSIT").assertIsDisplayed()
        composeRule.onNodeWithTag("product_type_SAVINGS_DAILY").assertIsDisplayed()
        composeRule.onNodeWithTag("product_type_SAVINGS_MIN_BALANCE").assertIsDisplayed()

        // Owner field and >1 year preset must NOT exist
        composeRule.onNodeWithTag("deposit_owner_input").assertDoesNotExist()
        composeRule.onNodeWithText("Кто / владелец").assertDoesNotExist()
        composeRule.onNodeWithText("Срок 2 года").assertDoesNotExist()

        // Days-only manual term input exists for DEPOSIT
        composeRule.onNodeWithTag("deposit_term_days_input").performScrollTo().assertIsDisplayed()

        // Switch to SAVINGS_MIN_BALANCE -> shows payout day & promo switch, hides term-in-days
        composeRule.onNodeWithTag("product_type_SAVINGS_MIN_BALANCE").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("deposit_term_days_input").assertDoesNotExist()
        composeRule.onNodeWithTag("savings_payout_day_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("savings_promo_switch").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("deposit_amount_input").performScrollTo().performTextInput("100000")
        composeRule.onNodeWithTag("savings_promo_switch").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("savings_promo_rate_input").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("deposit_save_btn").performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertTrue("Expected savings entity to be saved", saved != null)
        assertEquals(DepositProductType.SAVINGS_MIN_BALANCE.storageKey, saved!!.productType)
        assertEquals("", saved!!.ownerLabel)
        assertEquals(10_000_000L, saved!!.principalKopecks)
        assertEquals(2100, saved!!.promoRateBps)
    }

    @Test
    fun savingsMovementDialog_minBalanceWithdrawal_displaysLiveInterestLossWarning() {
        val today = CalendarDate(2026, 3, 15)
        val savings = DepositEntity(
            id = 1L,
            bankName = "Сбер",
            title = "Накопительный счёт",
            principalKopecks = 10_000_000L, // 100 000 ₽
            annualRateBps = 1800,
            startEpochDay = CalendarDate(2026, 3, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 3, 31).toEpochDay(),
            productType = DepositProductType.SAVINGS_MIN_BALANCE.storageKey,
            payoutDay = 31
        )
        val calc = DepositCalculator.calculate(savings, today)
        val uiState = BalanceUiState(
            isLoading = false,
            today = today,
            deposits = listOf(calc),
            totalDepositsKopecks = savings.principalKopecks,
            projectedDepositProfitKopecks = calc.projectedProfitKopecks
        )
        var confirmedDelta = 0L

        composeRule.setContent {
            BalanceTheme {
                CarouselScreen(
                    uiState = uiState,
                    initialSubTab = 2,
                    onPayCreditCard = { _, _, _ -> },
                    onMarkMinPaymentMade = {},
                    onSaveCreditCard = { _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
                    onDeleteCreditCard = {},
                    onSaveDeposit = {},
                    onToggleDepositClosed = { _, _ -> },
                    onDeleteDeposit = {},
                    onAddSavingsMovement = { _, delta, _, _ -> confirmedDelta = delta }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("savings_withdraw_btn_1").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("savings_movement_amount_input").performScrollTo().performTextInput("30000")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("savings_min_balance_warning").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("savings_movement_confirm_btn").performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals(-3_000_000L, confirmedDelta)
    }

    @Test
    fun analyticsScreen_carouselTab_displaysLiquidityProfitAndExpandsWaterfall() {
        val today = CalendarDate(2026, 3, 1)
        val deposit = DepositEntity(
            id = 1L,
            bankName = "Т-Банк",
            title = "Вклад 50к",
            principalKopecks = 5_000_000L,
            annualRateBps = 1800,
            startEpochDay = CalendarDate(2026, 2, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 3, 10).toEpochDay(),
            productType = DepositProductType.DEPOSIT.storageKey
        )
        val card = CreditCardEntity(
            id = 2L,
            accountId = 20L,
            bankName = "ВБ Банк",
            cardName = "WB Кэш",
            creditLimitKopecks = 15_000_000L,
            currentDebtKopecks = 10_000_000L,
            graceMode = GraceMode.CALENDAR_MONTH_END.storageKey,
            graceDays = 31,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = today.toEpochDay(),
            minPaymentDay = 31,
            minPaymentPercentBps = 300
        )
        val carouselSnap = com.example.domain.CarouselAnalyticsCalculator.calculate(
            cards = listOf(card),
            deposits = listOf(deposit),
            today = today
        )
        val uiState = BalanceUiState(
            isLoading = false,
            today = today,
            creditCards = listOf(GracePeriodCalculator.calculateCardStatus(card, today)),
            deposits = listOf(DepositCalculator.calculate(deposit, today)),
            carouselAnalytics = carouselSnap
        )

        composeRule.setContent {
            BalanceTheme {
                AnalyticsScreen(
                    uiState = uiState,
                    onSelectPeriod = {},
                    onShiftPeriod = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("analytics_main_tab_1").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("carousel_liquidity_card").assertIsDisplayed()
        composeRule.onNodeWithTag("carousel_required_daily_value").assertIsDisplayed()
        composeRule.onNodeWithTag("carousel_profit_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("carousel_month_profit_value").assertIsDisplayed()
        composeRule.onNodeWithTag("carousel_avg_month_profit_value").assertIsDisplayed()
        composeRule.onNodeWithTag("carousel_waterfall_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun quickTransactionSheet_switchOwnToCredit_selectsTopCreditAccount() {
        val today = CalendarDate(2026, 12, 22)
        val debit = AccountEntity(id = 1L, name = "Сбер Дебет", bankName = "Сбер", type = AccountType.DEBIT, balanceKopecks = 5_000_000L, colorHex = 0xFF16A34AL)
        val credit = AccountEntity(id = 2L, name = "Альфа 365", bankName = "Альфа-Банк", type = AccountType.CREDIT, balanceKopecks = 10_000_000L, colorHex = 0xFFEF4444L)
        val cat = CategoryEntity(id = 10L, name = "Продукты", type = TransactionType.EXPENSE, iconKey = "groceries", colorHex = 0xFF10B981L)

        var submittedAccountId = -1L

        composeRule.setContent {
            BalanceTheme {
                QuickTransactionSheet(
                    accounts = listOf(debit, credit),
                    categories = listOf(cat),
                    prefill = QuickAddPrefill(type = TransactionType.EXPENSE),
                    today = today,
                    onDismiss = {},
                    onRequestCreateAccount = {},
                    onSubmit = { _, _, _, accId, _, _, _, _ ->
                        submittedAccountId = accId
                    }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quick_add_source_credit").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("keypad_5").performScrollTo().performClick()
        composeRule.onNodeWithTag("keypad_0").performScrollTo().performClick()
        composeRule.onNodeWithTag("keypad_0").performScrollTo().performClick()
        composeRule.onNodeWithTag("quick_add_submit_btn").performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals(2L, submittedAccountId)
    }

    @Test
    fun accountsSettingsScreen_separatesDebitAndCreditGroups() {
        val debit = AccountEntity(id = 1L, name = "Т-Банк Black", bankName = "Т-Банк", type = AccountType.DEBIT, balanceKopecks = 3_000_000L, colorHex = 0xFFF59E0BL)
        val credit = AccountEntity(id = 2L, name = "WB Кэш", bankName = "ВБ Банк", type = AccountType.CREDIT, balanceKopecks = 8_000_000L, colorHex = 0xFFA855F7L)
        val uiState = BalanceUiState(
            isLoading = false,
            activeAccounts = listOf(debit, credit),
            allAccounts = listOf(debit, credit),
            ownFundsKopecks = 3_000_000L
        )

        composeRule.setContent {
            BalanceTheme {
                AccountsSettingsScreen(
                    uiState = uiState,
                    onAddAccount = {},
                    onEditAccount = {},
                    onArchiveAccount = { _, _ -> },
                    onAddCategory = { _, _, _, _ -> },
                    onDeleteCategory = {},
                    onCreditRemindersToggle = {},
                    onDepositRemindersToggle = {},
                    onShowLocalMessage = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_debit_accounts_section").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_credit_accounts_section").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_credit_row_2").assertIsDisplayed()

        // Collapse credit section -> row hides, header stays visible with debt summary
        composeRule.onNodeWithTag("settings_credit_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_credit_row_2").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_credit_accounts_section").assertIsDisplayed()

        // Re-expand credit section -> row returns
        composeRule.onNodeWithTag("settings_credit_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_credit_row_2").assertIsDisplayed()

        // Collapse debit section -> debit header stays visible
        composeRule.onNodeWithTag("settings_debit_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_debit_accounts_section").assertIsDisplayed()
    }

    @Test
    fun depositEditorSheet_savingsPlannedEndAndExcludeBufferSwitch_persistOnSave() {
        val today = CalendarDate(2026, 3, 1)
        val existingSavings = DepositEntity(
            id = 5L,
            bankName = "Т-Банк",
            title = "Социальный вклад",
            principalKopecks = 10_000_000L,
            annualRateBps = 3500,
            startEpochDay = today.toEpochDay(),
            endEpochDay = today.plusMonths(1).toEpochDay(),
            productType = DepositProductType.SAVINGS_DAILY.storageKey,
            payoutDay = 31
        )
        var saved: DepositEntity? = null

        composeRule.setContent {
            BalanceTheme {
                DepositEditorSheet(
                    existingDeposit = existingSavings,
                    onDismiss = {},
                    onDelete = {},
                    onSave = { saved = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("savings_planned_end_input").performScrollTo().performTextInput("15.05.2026")
        composeRule.onNodeWithTag("savings_exclude_buffer_switch").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("deposit_save_btn").performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()

        val result = requireNotNull(saved)
        assertEquals(CalendarDate(2026, 5, 15).toEpochDay(), result.plannedEndEpochDay)
        assertTrue(result.excludeFromLiquidityBuffer)
    }

    @Test
    fun analyticsScreen_carouselTabShowsProtectedNoticeAnd100PercentCoverageCap() {
        val today = CalendarDate(2026, 3, 1)
        val card = CreditCardEntity(
            id = 1L,
            accountId = 1L,
            bankName = "Т-Банк",
            cardName = "Платинум",
            creditLimitKopecks = 20_000_000L,
            currentDebtKopecks = 10_000_000L, // 100k debt
            graceMode = GraceMode.CALENDAR_MONTH_END.storageKey,
            graceDays = 31,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = today.toEpochDay(),
            minPaymentDay = 31,
            minPaymentPercentBps = 300
        )
        val socialDaily = DepositEntity(
            id = 10L,
            bankName = "ВТБ",
            title = "Социальный 35%",
            principalKopecks = 10_000_000L, // 100k at 35%
            annualRateBps = 3500,
            startEpochDay = today.toEpochDay(),
            endEpochDay = today.plusMonths(1).toEpochDay(),
            productType = DepositProductType.SAVINGS_DAILY.storageKey,
            payoutDay = 31
        )
        val normalDeposit = DepositEntity(
            id = 11L,
            bankName = "Сбер",
            title = "Вклад 15%",
            principalKopecks = 8_300_000L, // 83k -> total 183k vs 100k debt (183% raw!)
            annualRateBps = 1500,
            startEpochDay = today.toEpochDay(),
            endEpochDay = today.plusMonths(3).toEpochDay(),
            productType = DepositProductType.DEPOSIT.storageKey
        )
        val snap = com.example.domain.CarouselAnalyticsCalculator.calculate(
            cards = listOf(card),
            deposits = listOf(socialDaily, normalDeposit),
            today = today
        )
        val uiState = BalanceUiState(
            isLoading = false,
            today = today,
            creditCards = listOf(GracePeriodCalculator.calculateCardStatus(card, today)),
            deposits = listOf(
                DepositCalculator.calculate(socialDaily, today),
                DepositCalculator.calculate(normalDeposit, today)
            ),
            carouselAnalytics = snap
        )

        composeRule.setContent {
            BalanceTheme {
                AnalyticsScreen(
                    uiState = uiState,
                    initialMainTab = 1,
                    onSelectPeriod = {},
                    onShiftPeriod = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("carousel_protected_accounts_notice").assertIsDisplayed()
        composeRule.onNodeWithTag("carousel_weighted_rate_badge").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("carousel_breakdown_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("carousel_debt_coverage_badge").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Покрытие 100%").assertIsDisplayed()
    }
}
