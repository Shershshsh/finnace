package com.example.ui.screens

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CreditCardEntity
import com.example.data.local.DepositEntity
import com.example.domain.BankPresets
import com.example.domain.CalendarDate
import com.example.domain.CardCoverageStatus
import com.example.domain.CarouselAnalyticsSnapshot
import com.example.domain.CreditCardStatus
import com.example.domain.DepositCalculation
import com.example.domain.DepositProductType
import com.example.domain.GraceMode
import com.example.domain.GraceUrgency
import com.example.domain.MoneyFormatter
import com.example.domain.PaymentScheduleEvent
import com.example.domain.ProtectedSavingsAccount
import com.example.domain.ScheduleEventType
import com.example.telemetry.AppTelemetry
import com.example.ui.BalanceUiState
import com.example.ui.components.CreditCardEditorSheet
import com.example.ui.components.DepositEditorSheet
import com.example.ui.components.SavingsMovementDialog
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.MoneyTextStyles

private enum class ScheduleFilter(val labelRu: String) {
    ALL("Все"),
    CREDITS("Кредитки"),
    MATURITY("Закрытие"),
    PAYOUTS("Проценты")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarouselScreen(
    uiState: BalanceUiState,
    initialSubTab: Int = 0,
    onPayCreditCard: (cardAccountId: Long, suggestedAmountKopecks: Long, note: String) -> Unit,
    onMarkMinPaymentMade: (Long) -> Unit,
    onSaveCreditCard: (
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
    ) -> Unit,
    onDeleteCreditCard: (Long) -> Unit,
    onSaveDeposit: (DepositEntity) -> Unit,
    onToggleDepositClosed: (Long, Boolean) -> Unit,
    onDeleteDeposit: (Long) -> Unit,
    onAddSavingsMovement: (depositId: Long, amountDeltaKopecks: Long, epochDay: Long, note: String) -> Unit = { _, _, _, _ -> },
    onDeleteSavingsMovement: (Long) -> Unit = {},
    onOpenCarouselAnalytics: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedSubTab by remember { mutableIntStateOf(initialSubTab) }
    LaunchedEffect(initialSubTab) {
        selectedSubTab = initialSubTab
    }

    var showCardSheet by remember { mutableStateOf(false) }
    var editingCard by remember { mutableStateOf<CreditCardEntity?>(null) }

    var showDepositSheet by remember { mutableStateOf(false) }
    var editingDeposit by remember { mutableStateOf<DepositEntity?>(null) }

    var movementTarget by remember { mutableStateOf<Pair<DepositCalculation, Boolean>?>(null) }
    var scheduleFilter by remember { mutableStateOf(ScheduleFilter.ALL) }

    var expandedCardIds by remember { mutableStateOf(setOf<Long>()) }
    var expandedDepositIds by remember { mutableStateOf(setOf<Long>()) }

    val subTabs = listOf("Кредитки", "График", "Вклады")
    val carouselAnalytics = uiState.carouselAnalytics

    val filteredSchedule = remember(uiState.scheduleEvents, scheduleFilter) {
        when (scheduleFilter) {
            ScheduleFilter.ALL -> uiState.scheduleEvents
            ScheduleFilter.CREDITS -> uiState.scheduleEvents.filter {
                it.type == ScheduleEventType.CREDIT_GRACE_END || it.type == ScheduleEventType.CREDIT_MIN_PAYMENT
            }
            ScheduleFilter.MATURITY -> uiState.scheduleEvents.filter {
                it.type == ScheduleEventType.DEPOSIT_MATURITY || it.type == ScheduleEventType.SAVINGS_PLANNED_END
            }
            ScheduleFilter.PAYOUTS -> uiState.scheduleEvents.filter {
                it.type == ScheduleEventType.SAVINGS_PAYOUT || it.type == ScheduleEventType.SAVINGS_PROMO_END
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Compact screen header + add action
        item(key = "carousel_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Кредитная карусель",
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                when (selectedSubTab) {
                    0 -> FilledTonalButton(
                        onClick = {
                            editingCard = null
                            showCardSheet = true
                            AppTelemetry.logEvent("card_editor_opened", mapOf("mode" to "new", "source" to "header_btn"))
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.testTag("carousel_add_card_btn")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Карта")
                    }
                    2 -> FilledTonalButton(
                        onClick = {
                            editingDeposit = null
                            showDepositSheet = true
                            AppTelemetry.logEvent("deposit_editor_opened", mapOf("mode" to "new", "source" to "header_btn"))
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.testTag("carousel_add_deposit_btn")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Вклад / счёт")
                    }
                }
            }
        }

        // Segmented sub-tab selector
        item(key = "carousel_tabs") {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                subTabs.forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = selectedSubTab == index,
                        onClick = {
                            selectedSubTab = index
                            AppTelemetry.logEvent("carousel_subtab_selected", mapOf("index" to index, "label" to label))
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = subTabs.size),
                        modifier = Modifier.testTag("carousel_subtab_$index")
                    ) {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // Compact quick-jump pill to Carousel Analytics
        if (carouselAnalytics != null && carouselAnalytics.hasAnyCarouselData) {
            item(key = "carousel_analytics_pill") {
                CarouselAnalyticsBannerPill(
                    snapshot = carouselAnalytics,
                    onClick = onOpenCarouselAnalytics
                )
            }
        }

        when (selectedSubTab) {
            // ================= TAB 0: CREDIT CARDS =================
            0 -> {
                item(key = "credit_summary") {
                    CreditSummaryCard(
                        totalLimitKopecks = uiState.totalCreditLimitKopecks,
                        totalDebtKopecks = uiState.totalCreditDebtKopecks,
                        cardCount = uiState.creditCards.size
                    )
                }

                if (uiState.creditCards.isEmpty()) {
                    item(key = "empty_cards") {
                        EmptyCarouselState(
                            icon = Icons.Outlined.CreditCard,
                            title = "Кредитных карт пока нет",
                            subtitle = "Добавьте карты с условиями грейс-периода (от выписки, от покупки или до конца месяца), чтобы контролировать платежи без процентов.",
                            buttonLabel = "Добавить кредитную карту",
                            tag = "empty_add_credit_card",
                            onAction = {
                                editingCard = null
                                showCardSheet = true
                            }
                        )
                    }
                } else {
                    items(uiState.creditCards, key = { "card_${it.card.id}" }) { status ->
                        val isExpanded = status.card.id in expandedCardIds
                        CreditCardCarouselItem(
                            status = status,
                            coverage = carouselAnalytics?.cardCoverage?.get(status.card.id),
                            expanded = isExpanded,
                            onToggleExpand = {
                                expandedCardIds = if (isExpanded) {
                                    expandedCardIds - status.card.id
                                } else {
                                    expandedCardIds + status.card.id
                                }
                            },
                            onEdit = {
                                editingCard = status.card
                                showCardSheet = true
                                AppTelemetry.logEvent(
                                    "card_editor_opened",
                                    mapOf("mode" to "edit", "card_id" to status.card.id, "bank" to status.card.bankName)
                                )
                            },
                            onPayFull = {
                                AppTelemetry.logEvent(
                                    "card_pay_button_clicked",
                                    mapOf("kind" to "full", "card_id" to status.card.id, "amount_rub" to AppTelemetry.formatRubles(status.card.currentDebtKopecks))
                                )
                                onPayCreditCard(
                                    status.card.accountId,
                                    status.card.currentDebtKopecks,
                                    "Погашение ${status.card.cardName}"
                                )
                            },
                            onPayMin = {
                                AppTelemetry.logEvent(
                                    "card_pay_button_clicked",
                                    mapOf("kind" to "min", "card_id" to status.card.id, "amount_rub" to AppTelemetry.formatRubles(status.minPaymentAmountKopecks))
                                )
                                onPayCreditCard(
                                    status.card.accountId,
                                    status.minPaymentAmountKopecks,
                                    "Мин. платёж ${status.card.cardName}"
                                )
                            },
                            onMarkMinDone = { onMarkMinPaymentMade(status.card.id) }
                        )
                    }
                }
            }

            // ================= TAB 1: PAYMENT SCHEDULE =================
            1 -> {
                if (uiState.scheduleEvents.isEmpty()) {
                    item(key = "empty_schedule") {
                        EmptyCarouselState(
                            icon = Icons.Outlined.CalendarMonth,
                            title = "В ближайшие 90 дней дат нет",
                            subtitle = "Когда появится задолженность по кредитным картам или активные вклады, здесь выстроится единый график платежей и закрытий.",
                            buttonLabel = "Добавить карту",
                            tag = "empty_schedule_add_card",
                            onAction = {
                                selectedSubTab = 0
                                editingCard = null
                                showCardSheet = true
                            }
                        )
                    }
                } else {
                    item(key = "schedule_controls") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(ScheduleFilter.entries, key = { it.name }) { filter ->
                                    FilterChip(
                                        selected = scheduleFilter == filter,
                                        onClick = { scheduleFilter = filter },
                                        label = { Text(filter.labelRu) },
                                        modifier = Modifier.testTag("schedule_filter_${filter.name}")
                                    )
                                }
                            }
                            ScheduleColorLegend()
                        }
                    }

                    if (filteredSchedule.isEmpty()) {
                        item(key = "empty_filtered_schedule") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "По выбранному фильтру событий в ближайшие 90 дней нет.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        items(filteredSchedule, key = { it.id }) { event ->
                            val linkedCard = event.creditCardId?.let { cid ->
                                uiState.creditCards.firstOrNull { it.card.id == cid }
                            }
                            ScheduleEventCard(
                                event = event,
                                onPayClick = linkedCard?.let { status ->
                                    {
                                        onPayCreditCard(
                                            status.card.accountId,
                                            event.amountKopecks,
                                            "${event.type.labelRu}: ${status.card.cardName}"
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // ================= TAB 2: DEPOSITS =================
            2 -> {
                item(key = "deposits_summary") {
                    DepositSummaryCard(
                        totalPrincipalKopecks = uiState.totalDepositsKopecks,
                        projectedProfitKopecks = uiState.projectedDepositProfitKopecks,
                        weightedAverageRateBps = carouselAnalytics?.weightedAverageRateBps ?: 0,
                        activeCount = uiState.deposits.count { !it.deposit.isClosed }
                    )
                }

                if (uiState.deposits.isEmpty()) {
                    item(key = "empty_deposits") {
                        EmptyCarouselState(
                            icon = Icons.Outlined.Savings,
                            title = "Вкладов и счетов пока нет",
                            subtitle = "Добавьте вклады с фиксированным сроком или накопительные счета (ежедневный процент и на минимальный остаток).",
                            buttonLabel = "Добавить вклад или счёт",
                            tag = "empty_add_deposit",
                            onAction = {
                                editingDeposit = null
                                showDepositSheet = true
                            }
                        )
                    }
                } else {
                    items(uiState.deposits, key = { "dep_${it.deposit.id}" }) { calc ->
                        val isExpanded = calc.deposit.id in expandedDepositIds
                        val protectedInfo = carouselAnalytics?.protectedAccounts?.firstOrNull { it.depositId == calc.deposit.id }
                        DepositCarouselItem(
                            calc = calc,
                            protectedAccount = protectedInfo,
                            expanded = isExpanded,
                            onToggleExpand = {
                                expandedDepositIds = if (isExpanded) {
                                    expandedDepositIds - calc.deposit.id
                                } else {
                                    expandedDepositIds + calc.deposit.id
                                }
                            },
                            onEdit = {
                                editingDeposit = calc.deposit
                                showDepositSheet = true
                            },
                            onToggleClosed = {
                                onToggleDepositClosed(calc.deposit.id, !calc.deposit.isClosed)
                            },
                            onTopUp = { movementTarget = calc to false },
                            onWithdraw = { movementTarget = calc to true },
                            onDeleteMovement = onDeleteSavingsMovement
                        )
                    }
                }
            }
        }
    }

    if (showCardSheet) {
        CreditCardEditorSheet(
            existingCard = editingCard,
            onDismiss = { showCardSheet = false },
            onDelete = { id ->
                onDeleteCreditCard(id)
                showCardSheet = false
            },
            onSave = { id, bank, name, limit, debt, mode, graceDays, stmtDay, payWindow, graceStart, minDay, minBps, reminders, colorHex ->
                onSaveCreditCard(
                    id, bank, name, limit, debt, mode, graceDays, stmtDay, payWindow, graceStart, minDay, minBps, reminders, colorHex
                )
                showCardSheet = false
            }
        )
    }

    if (showDepositSheet) {
        DepositEditorSheet(
            existingDeposit = editingDeposit,
            onDismiss = { showDepositSheet = false },
            onDelete = { id ->
                onDeleteDeposit(id)
                showDepositSheet = false
            },
            onSave = { deposit ->
                onSaveDeposit(deposit)
                showDepositSheet = false
            }
        )
    }

    movementTarget?.let { (calc, isWithdrawal) ->
        SavingsMovementDialog(
            calc = calc,
            isWithdrawal = isWithdrawal,
            today = uiState.today,
            onDismiss = { movementTarget = null },
            onConfirm = { delta, epochDay, note ->
                onAddSavingsMovement(calc.deposit.id, delta, epochDay, note)
                movementTarget = null
            }
        )
    }
}

@Composable
private fun CarouselAnalyticsBannerPill(
    snapshot: CarouselAnalyticsSnapshot,
    onClick: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val accent = if (snapshot.hasDeficit) financeColors.expense else financeColors.income
    val summaryText = if (snapshot.hasDeficit) {
        "На ежедн. % не хватает ${MoneyFormatter.formatCompactKopecks(snapshot.deficitAmountKopecks)}"
    } else {
        "Прибыль: +${MoneyFormatter.formatCompactKopecks(snapshot.calendarMonthProfitKopecks)}/мес · ср. +${MoneyFormatter.formatCompactKopecks(snapshot.averageMonthlyProfitKopecks)}"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("carousel_open_analytics_btn")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Analytics,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Аналитика карусели",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = summaryText,
                    style = MoneyTextStyles.caption,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = "Открыть карусельную аналитику",
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun ScheduleColorLegend() {
    val financeColors = LocalFinanceColors.current
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        item { ScheduleLegendChip("Закрытие", financeColors.income) }
        item { ScheduleLegendChip("Выплата %", financeColors.interestPayout) }
        item { ScheduleLegendChip("Промо", financeColors.promoEnd) }
        item { ScheduleLegendChip("Мин. платёж", financeColors.warning) }
        item { ScheduleLegendChip("Грейс", financeColors.expense) }
    }
}

@Composable
private fun ScheduleLegendChip(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CreditSummaryCard(
    totalLimitKopecks: Long,
    totalDebtKopecks: Long,
    cardCount: Int
) {
    val financeColors = LocalFinanceColors.current
    val available = (totalLimitKopecks - totalDebtKopecks).coerceAtLeast(0L)
    val utilization = if (totalLimitKopecks > 0L) {
        (totalDebtKopecks.toFloat() / totalLimitKopecks.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "Долг по карусели ($cardCount)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = MoneyFormatter.formatKopecks(totalDebtKopecks),
                        style = MoneyTextStyles.medium,
                        color = if (totalDebtKopecks > 0L) financeColors.expense else financeColors.income
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Доступно из ${MoneyFormatter.formatCompactKopecks(totalLimitKopecks)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = MoneyFormatter.formatKopecks(available),
                        style = MoneyTextStyles.small,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            LinearProgressIndicator(
                progress = { utilization },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = if (utilization > 0.7f) financeColors.expense else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun CreditCardCarouselItem(
    status: CreditCardStatus,
    coverage: CardCoverageStatus?,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onEdit: () -> Unit,
    onPayFull: () -> Unit,
    onPayMin: () -> Unit,
    onMarkMinDone: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val card = status.card
    val bankColor = Color(card.colorHex)

    val (badgeLabel, badgeColor) = when (status.urgency) {
        GraceUrgency.NO_DEBT -> "Без долга" to financeColors.income
        GraceUrgency.SAFE -> "В грейсе" to financeColors.income
        GraceUrgency.UPCOMING -> "Скоро платёж" to financeColors.warning
        GraceUrgency.URGENT -> "Срочно" to financeColors.expense
        GraceUrgency.OVERDUE -> "Просрочка!" to financeColors.expense
    }

    val coverageColor = when (coverage) {
        CardCoverageStatus.COVERED_BY_DEPOSITS -> financeColors.income
        CardCoverageStatus.COVERED_WITH_DAILY -> financeColors.interestPayout
        CardCoverageStatus.NEEDS_TOPUP -> financeColors.expense
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (status.urgency == GraceUrgency.URGENT || status.urgency == GraceUrgency.OVERDUE) 1.5.dp else 1.dp,
            color = if (status.urgency == GraceUrgency.URGENT || status.urgency == GraceUrgency.OVERDUE) {
                financeColors.expense.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("credit_card_item_${card.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Compact clickable header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(bankColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = BankPresets.shortCodeForBank(card.bankName),
                            style = MaterialTheme.typography.labelMedium,
                            color = bankColor
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = card.cardName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (status.mode == GraceMode.CALENDAR_MONTH_END) {
                                "${card.bankName} · до конца мес."
                            } else {
                                "${card.bankName} · ${card.graceDays} дн."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = badgeColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    IconButton(onClick = onToggleExpand) {
                        Icon(
                            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (expanded) "Свернуть детали карты" else "Показать детали карты",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Compact debt & progress bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (card.currentDebtKopecks > 0L) {
                            "Долг ${MoneyFormatter.formatKopecks(card.currentDebtKopecks)}"
                        } else {
                            "Долга нет"
                        },
                        style = MoneyTextStyles.small,
                        color = if (card.currentDebtKopecks > 0L) MaterialTheme.colorScheme.onSurface else financeColors.income
                    )
                    Text(
                        text = "лимит ${MoneyFormatter.formatCompactKopecks(card.creditLimitKopecks)}",
                        style = MoneyTextStyles.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(
                    progress = { status.utilizationFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = bankColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round
                )
            }

            // Compact single-line deadline + coverage summary
            if (card.currentDebtKopecks > 0L) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val nextInfo = status.graceEndDate?.let { ge ->
                        val d = status.daysToGraceEnd ?: 0
                        val whenStr = when {
                            d < 0 -> "просрочено ${MoneyFormatter.formatDaysRu(-d)}"
                            d == 0 -> "сегодня!"
                            else -> "ещё ${MoneyFormatter.formatDaysRu(d)}"
                        }
                        "Грейс до ${ge.formatShortRu()} · $whenStr"
                    } ?: ""
                    Text(
                        text = nextInfo,
                        style = MaterialTheme.typography.labelSmall,
                        color = if ((status.daysToGraceEnd ?: 99) <= 5) financeColors.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (coverage != null && coverage != CardCoverageStatus.NO_DEBT) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = coverageColor.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = coverage.badgeRu,
                                style = MaterialTheme.typography.labelSmall,
                                color = coverageColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // Collapsible full details & actions
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    if (card.currentDebtKopecks > 0L) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                status.graceEndDate?.let { graceEnd ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = "Конец грейса (без %)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = graceEnd.formatFullRu(),
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                        Text(
                                            text = MoneyFormatter.formatKopecks(card.currentDebtKopecks),
                                            style = MoneyTextStyles.small
                                        )
                                    }
                                }
                                status.nextMinPaymentDate?.let { minDate ->
                                    val dMin = status.daysToMinPayment ?: 0
                                    val minColor = if (dMin <= 0) financeColors.expense else financeColors.warning
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Мин. платёж (${MoneyFormatter.formatRateBps(card.minPaymentPercentBps)})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "${minDate.formatShortRu()} · " + when {
                                                    dMin < 0 -> "просрочено"
                                                    dMin == 0 -> "сегодня"
                                                    else -> "через ${MoneyFormatter.formatDaysRu(dMin)}"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = minColor
                                            )
                                        }
                                        Text(
                                            text = MoneyFormatter.formatKopecks(status.minPaymentAmountKopecks),
                                            style = MoneyTextStyles.small,
                                            color = minColor
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onPayFull,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("card_pay_full_${card.id}")
                            ) {
                                Text("Внести", maxLines = 1)
                            }
                            if (status.nextMinPaymentDate != null) {
                                OutlinedButton(
                                    onClick = onPayMin,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Мин. платёж", maxLines = 1)
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Грейс запустится автоматически при первой трате по карте.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (card.currentDebtKopecks > 0L && status.nextMinPaymentDate != null) {
                            TextButton(
                                onClick = onMarkMinDone,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Мин. внесён", style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            Spacer(Modifier.width(1.dp))
                        }
                        TextButton(
                            onClick = onEdit,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Условия", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleEventCard(
    event: PaymentScheduleEvent,
    onPayClick: (() -> Unit)?
) {
    val financeColors = LocalFinanceColors.current
    val accent = when (event.type) {
        ScheduleEventType.CREDIT_GRACE_END -> financeColors.expense
        ScheduleEventType.CREDIT_MIN_PAYMENT -> financeColors.warning
        ScheduleEventType.DEPOSIT_MATURITY -> financeColors.income
        ScheduleEventType.SAVINGS_PAYOUT -> financeColors.interestPayout
        ScheduleEventType.SAVINGS_PROMO_END -> financeColors.promoEnd
        ScheduleEventType.SAVINGS_PLANNED_END -> MaterialTheme.colorScheme.primary
    }
    val amountPrefix = when (event.type) {
        ScheduleEventType.DEPOSIT_MATURITY,
        ScheduleEventType.SAVINGS_PAYOUT,
        ScheduleEventType.SAVINGS_PLANNED_END -> "+"
        ScheduleEventType.CREDIT_GRACE_END,
        ScheduleEventType.CREDIT_MIN_PAYMENT -> "−"
        ScheduleEventType.SAVINGS_PROMO_END -> ""
    }
    val amountColor = when (event.type) {
        ScheduleEventType.DEPOSIT_MATURITY -> financeColors.income
        ScheduleEventType.SAVINGS_PAYOUT -> financeColors.interestPayout
        ScheduleEventType.SAVINGS_PLANNED_END -> MaterialTheme.colorScheme.primary
        ScheduleEventType.CREDIT_GRACE_END -> financeColors.expense
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("schedule_event_${event.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(42.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = event.type.labelRu,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = event.date.formatShortRu(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            event.daysUntil < 0 -> "просрочено"
                            event.daysUntil == 0 -> "сегодня"
                            else -> "${MoneyFormatter.formatDaysRu(event.daysUntil)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (event.isUrgent) accent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${event.bankName} · ${event.title}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = event.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "$amountPrefix${MoneyFormatter.formatKopecks(event.amountKopecks)}",
                    style = MoneyTextStyles.small,
                    color = amountColor
                )
                if (onPayClick != null) {
                    TextButton(
                        onClick = onPayClick,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("Внести", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun DepositSummaryCard(
    totalPrincipalKopecks: Long,
    projectedProfitKopecks: Long,
    weightedAverageRateBps: Int,
    activeCount: Int
) {
    val financeColors = LocalFinanceColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Вклады и счета ($activeCount)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = MoneyFormatter.formatKopecks(totalPrincipalKopecks),
                    style = MoneyTextStyles.medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (weightedAverageRateBps > 0) {
                    Text(
                        text = "Ср. взвеш. ставка: ${MoneyFormatter.formatRateBps(weightedAverageRateBps)}",
                        style = MoneyTextStyles.caption,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "Ожидаемый доход",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "+${MoneyFormatter.formatKopecks(projectedProfitKopecks)}",
                    style = MoneyTextStyles.small,
                    color = financeColors.income
                )
            }
        }
    }
}

@Composable
private fun DepositCarouselItem(
    calc: DepositCalculation,
    protectedAccount: ProtectedSavingsAccount? = null,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onEdit: () -> Unit,
    onToggleClosed: () -> Unit,
    onTopUp: () -> Unit,
    onWithdraw: () -> Unit,
    onDeleteMovement: (Long) -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val deposit = calc.deposit
    val bankColor = Color(BankPresets.colorForBank(deposit.bankName))
    val isSavings = calc.productType.isSavings
    var showMovements by remember(deposit.id) { mutableStateOf(false) }

    val reminderBadges = buildList {
        if (deposit.notify7Days) add("7д")
        if (deposit.notify3Days) add("3д")
        if (deposit.notify1Day) add("1д")
        if (deposit.notifyOnDay) add("в день")
    }

    val profitColor = if (isSavings) financeColors.interestPayout else financeColors.income

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (deposit.isClosed) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("deposit_item_${deposit.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Compact clickable header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(bankColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = BankPresets.shortCodeForBank(deposit.bankName),
                            style = MaterialTheme.typography.labelMedium,
                            color = bankColor
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = deposit.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = deposit.bankName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = calc.productType.badgeRu,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = if (calc.isPromoActive) {
                            financeColors.promoEnd.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                    ) {
                        Text(
                            text = MoneyFormatter.formatRateBps(calc.effectiveRateBps),
                            style = MoneyTextStyles.caption,
                            color = if (calc.isPromoActive) financeColors.promoEnd else MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    IconButton(onClick = onToggleExpand) {
                        Icon(
                            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (expanded) "Свернуть детали" else "Показать детали",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Compact balance + profit + timeline strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = MoneyFormatter.formatKopecks(deposit.principalKopecks),
                        style = MoneyTextStyles.medium
                    )
                    val dateLine = when {
                        deposit.isClosed -> "Закрыт"
                        isSavings && (calc.daysToPayout ?: calc.daysRemaining) <= 0 -> "Выплата сегодня"
                        isSavings -> "Выплата ${calc.nextPayoutDate?.formatShortRu() ?: ""} · ${MoneyFormatter.formatDaysRu(calc.daysToPayout ?: calc.daysRemaining)}"
                        calc.daysRemaining <= 0 -> "Срок истёк (${calc.endDate.formatShortRu()})"
                        else -> "До ${calc.endDate.formatShortRu()} · ${MoneyFormatter.formatDaysRu(calc.daysRemaining)}"
                    }
                    Text(
                        text = dateLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (calc.daysRemaining <= 7 && !deposit.isClosed) financeColors.warning else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isSavings && !deposit.isClosed) {
                        val badges = buildList {
                            if (calc.productType == DepositProductType.SAVINGS_MIN_BALANCE &&
                                calc.safeWithdrawalWindowStart != null &&
                                calc.safeWithdrawalWindowEnd != null
                            ) {
                                val prefix = if (calc.isInSafeWithdrawalWindow) "Окно снятия сейчас" else "Окно снятия"
                                add("$prefix: ${calc.safeWithdrawalWindowStart.formatShortRu()}–${calc.safeWithdrawalWindowEnd.formatShortRu()}")
                            }
                            calc.plannedEndDate?.let { add("План до ${it.formatShortRu()}") }
                            if (protectedAccount != null) {
                                add(
                                    if (protectedAccount.isAutoProtected) "Высокий % · не буфер"
                                    else "Не в буфере"
                                )
                            }
                        }
                        if (badges.isNotEmpty()) {
                            Text(
                                text = badges.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    protectedAccount != null -> financeColors.warning
                                    calc.isInSafeWithdrawalWindow -> financeColors.income
                                    else -> MaterialTheme.colorScheme.primary
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "+${MoneyFormatter.formatKopecks(calc.projectedProfitKopecks)}",
                        style = MoneyTextStyles.small,
                        color = profitColor
                    )
                    Text(
                        text = if (isSavings) "за период" else "к закрытию",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LinearProgressIndicator(
                progress = { calc.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = if (calc.daysRemaining <= 7 && !deposit.isClosed) financeColors.warning else profitColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = StrokeCap.Round
            )

            // Quick Top-Up / Withdraw row kept 1-tap accessible for active savings accounts
            if (isSavings && !deposit.isClosed) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onTopUp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("savings_topup_btn_${deposit.id}")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Пополнить", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onWithdraw,
                        enabled = deposit.principalKopecks > 0L,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("savings_withdraw_btn_${deposit.id}")
                    ) {
                        Icon(Icons.Outlined.Remove, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Снять", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // Collapsible details section
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    if (isSavings && calc.isPromoActive && calc.promoEndDate != null) {
                        val daysLeft = calc.daysToPromoEnd ?: 0
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = financeColors.promoEnd.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Промо ${MoneyFormatter.formatRateBps(deposit.promoRateBps ?: calc.effectiveRateBps)} до ${calc.promoEndDate.formatShortRu()} (ещё ${MoneyFormatter.formatDaysRu(daysLeft.coerceAtLeast(0))}), далее ${MoneyFormatter.formatRateBps(deposit.annualRateBps)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = financeColors.promoEnd,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    if (isSavings) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (calc.productType == DepositProductType.SAVINGS_DAILY) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Начислено за период", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("+${MoneyFormatter.formatKopecks(calc.accruedSoFarKopecks)}", style = MoneyTextStyles.caption, color = financeColors.interestPayout)
                                    }
                                } else {
                                    val minBal = calc.minBalanceInPeriodKopecks ?: deposit.principalKopecks
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("База % (мин. остаток)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(MoneyFormatter.formatKopecks(minBal), style = MoneyTextStyles.caption)
                                    }
                                    val nextPeriodProfit = calc.nextPeriodProjectedProfitKopecks
                                    if (deposit.principalKopecks > minBal && calc.nextPayoutDate != null && nextPeriodProfit != null) {
                                        Text(
                                            text = "Полный остаток с ${calc.nextPayoutDate.plusDays(1).formatShortRu()} (+${MoneyFormatter.formatKopecks(nextPeriodProfit)})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Старт: ${calc.startDate.formatNumeric()}", style = MoneyTextStyles.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(calc.payoutMode.titleRu, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    if (isSavings && calc.movements.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showMovements = !showMovements }
                                        .padding(horizontal = 10.dp, vertical = 10.dp)
                                        .testTag("savings_history_toggle_${deposit.id}"),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Операции по счёту (${calc.movements.size})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Icon(
                                        imageVector = if (showMovements) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                        contentDescription = if (showMovements) "Скрыть операции" else "Показать операции",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                AnimatedVisibility(visible = showMovements) {
                                    Column(modifier = Modifier.padding(start = 10.dp, end = 4.dp, bottom = 6.dp)) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        calc.movements.take(15).forEach { mv ->
                                            val isPositive = mv.amountDeltaKopecks > 0L
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = mv.note.ifBlank { if (isPositive) "Пополнение" else "Снятие" },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = CalendarDate.fromEpochDay(mv.epochDay).formatShortRu(),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = MoneyFormatter.formatKopecks(mv.amountDeltaKopecks, showSign = true),
                                                        style = MoneyTextStyles.caption,
                                                        color = if (isPositive) financeColors.income else financeColors.expense
                                                    )
                                                    IconButton(
                                                        onClick = { onDeleteMovement(mv.id) },
                                                        modifier = Modifier.testTag("savings_movement_delete_${mv.id}")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.DeleteOutline,
                                                            contentDescription = "Отменить операцию",
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(16.dp)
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = if (reminderBadges.isNotEmpty() && !deposit.isClosed) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (reminderBadges.isNotEmpty()) reminderBadges.joinToString(" · ") else "Без уведомл.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = onEdit,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Изменить", style = MaterialTheme.typography.labelMedium)
                            }
                            TextButton(
                                onClick = onToggleClosed,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = if (deposit.isClosed) "Возобновить" else "Закрыть",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyCarouselState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    buttonLabel: String,
    tag: String,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onAction,
                modifier = Modifier.testTag(tag)
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(buttonLabel)
            }
        }
    }
}
