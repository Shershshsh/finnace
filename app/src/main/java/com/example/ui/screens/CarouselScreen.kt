package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import com.example.domain.CreditCardStatus
import com.example.domain.DepositCalculation
import com.example.domain.GraceMode
import com.example.domain.GraceUrgency
import com.example.domain.MoneyFormatter
import com.example.domain.PaymentScheduleEvent
import com.example.domain.ScheduleEventType
import com.example.telemetry.AppTelemetry
import com.example.ui.BalanceUiState
import com.example.ui.components.CreditCardEditorSheet
import com.example.ui.components.DepositEditorSheet
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.MoneyTextStyles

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

    val subTabs = listOf("Кредитки", "График", "Вклады")

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Screen header + add action
        item(key = "carousel_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Кредитная карусель",
                        style = MaterialTheme.typography.headlineLarge
                    )
                    Text(
                        text = "Грейс-периоды, график и вклады",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                when (selectedSubTab) {
                    0 -> FilledTonalButton(
                        onClick = {
                            editingCard = null
                            showCardSheet = true
                            AppTelemetry.logEvent("card_editor_opened", mapOf("mode" to "new", "source" to "header_btn"))
                        },
                        modifier = Modifier.testTag("carousel_add_card_btn")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Карта")
                    }
                    2 -> FilledTonalButton(
                        onClick = {
                            editingDeposit = null
                            showDepositSheet = true
                            AppTelemetry.logEvent("deposit_editor_opened", mapOf("mode" to "new", "source" to "header_btn"))
                        },
                        modifier = Modifier.testTag("carousel_add_deposit_btn")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Вклад")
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
                            subtitle = "Добавьте карты с условиями грейс-периода (от выписки или от даты покупки), чтобы контролировать все платежи без процентов.",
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
                        CreditCardCarouselItem(
                            status = status,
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
                    item(key = "schedule_hint") {
                        Text(
                            text = "Ключевые даты на ближайшие 90 дней (${uiState.scheduleEvents.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(uiState.scheduleEvents, key = { it.id }) { event ->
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

            // ================= TAB 2: DEPOSITS =================
            2 -> {
                item(key = "deposits_summary") {
                    DepositSummaryCard(
                        totalPrincipalKopecks = uiState.totalDepositsKopecks,
                        projectedProfitKopecks = uiState.projectedDepositProfitKopecks,
                        activeCount = uiState.deposits.count { !it.deposit.isClosed }
                    )
                }

                if (uiState.deposits.isEmpty()) {
                    item(key = "empty_deposits") {
                        EmptyCarouselState(
                            icon = Icons.Outlined.Savings,
                            title = "Вкладов пока нет",
                            subtitle = "Добавьте все ваши вклады: банк, владелец, ставка, дата открытия и окончания. Приложение напомнит о ключевых датах заранее.",
                            buttonLabel = "Добавить вклад",
                            tag = "empty_add_deposit",
                            onAction = {
                                editingDeposit = null
                                showDepositSheet = true
                            }
                        )
                    }
                } else {
                    items(uiState.deposits, key = { "dep_${it.deposit.id}" }) { calc ->
                        DepositCarouselItem(
                            calc = calc,
                            onEdit = {
                                editingDeposit = calc.deposit
                                showDepositSheet = true
                            },
                            onToggleClosed = {
                                onToggleDepositClosed(calc.deposit.id, !calc.deposit.isClosed)
                            }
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
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "Общий долг по карусели",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = MoneyFormatter.formatKopecks(totalDebtKopecks),
                        style = MoneyTextStyles.large,
                        color = if (totalDebtKopecks > 0L) financeColors.expense else financeColors.income
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Доступно из лимита",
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
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (utilization > 0.7f) financeColors.expense else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = StrokeCap.Round
            )
            Text(
                text = "Карт в карусели: $cardCount • Общий лимит: ${MoneyFormatter.formatKopecks(totalLimitKopecks)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CreditCardCarouselItem(
    status: CreditCardStatus,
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

    Surface(
        shape = RoundedCornerShape(20.dp),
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
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(bankColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = BankPresets.shortCodeForBank(card.bankName),
                            style = MaterialTheme.typography.labelLarge,
                            color = bankColor
                        )
                    }
                    Column {
                        Text(
                            text = card.cardName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${card.bankName} • ${status.mode.titleRu} (${card.graceDays} дн.)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(onClick = onEdit) {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = "Изменить условия карты",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Debt / Limit bar
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Долг: ${MoneyFormatter.formatKopecks(card.currentDebtKopecks)}",
                        style = MoneyTextStyles.medium,
                        color = if (card.currentDebtKopecks > 0L) MaterialTheme.colorScheme.onSurface else financeColors.income
                    )
                    Text(
                        text = "из ${MoneyFormatter.formatKopecks(card.creditLimitKopecks)}",
                        style = MoneyTextStyles.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(
                    progress = { status.utilizationFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = bankColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round
                )
            }

            // Grace dates info panel when debt > 0
            if (card.currentDebtKopecks > 0L) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        status.graceEndDate?.let { graceEnd ->
                            val daysText = status.daysToGraceEnd?.let { d ->
                                when {
                                    d < 0 -> "Просрочено на ${MoneyFormatter.formatDaysRu(-d)}"
                                    d == 0 -> "Сегодня последний день!"
                                    else -> "Осталось ${MoneyFormatter.formatDaysRu(d)}"
                                }
                            } ?: ""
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
                                        text = "${graceEnd.formatFullRu()} • $daysText",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if ((status.daysToGraceEnd ?: 99) <= 5) financeColors.expense
                                        else MaterialTheme.colorScheme.onSurface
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
                            val minSubText = when {
                                dMin < 0 -> "${minDate.formatShortRu()} • Просрочено на ${MoneyFormatter.formatDaysRu(-dMin)}"
                                dMin == 0 -> "${minDate.formatShortRu()} • Сегодня!"
                                else -> "${minDate.formatShortRu()} • через ${MoneyFormatter.formatDaysRu(dMin)}"
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Ближайший мин. платёж (${MoneyFormatter.formatRateBps(card.minPaymentPercentBps)})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = minSubText,
                                        style = MaterialTheme.typography.labelLarge,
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

                // Action buttons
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
                        Text("Внести платёж", maxLines = 1)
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
                if (status.nextMinPaymentDate != null) {
                    TextButton(
                        onClick = onMarkMinDone,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Уже внёс минимальный платёж")
                    }
                }
            } else {
                Text(
                    text = "Задолженность погашена. Грейс запустится автоматически при первой трате по карте.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Left vertical accent indicator
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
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
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            event.daysUntil < 0 -> "• просрочено"
                            event.daysUntil == 0 -> "• сегодня"
                            else -> "• через ${MoneyFormatter.formatDaysRu(event.daysUntil)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (event.isUrgent) accent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${event.bankName} • ${event.title}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = event.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = MoneyFormatter.formatKopecks(event.amountKopecks),
                    style = MoneyTextStyles.small,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (onPayClick != null) {
                    TextButton(
                        onClick = onPayClick,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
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
    activeCount: Int
) {
    val financeColors = LocalFinanceColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "Всего во вкладах",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = MoneyFormatter.formatKopecks(totalPrincipalKopecks),
                        style = MoneyTextStyles.large,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Прогноз процентов",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "+${MoneyFormatter.formatKopecks(projectedProfitKopecks)}",
                        style = MoneyTextStyles.medium,
                        color = financeColors.income
                    )
                }
            }
            Text(
                text = "Активных вкладов: $activeCount",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DepositCarouselItem(
    calc: DepositCalculation,
    onEdit: () -> Unit,
    onToggleClosed: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val deposit = calc.deposit
    val bankColor = Color(BankPresets.colorForBank(deposit.bankName))

    val reminderBadges = buildList {
        if (deposit.notify7Days) add("7д")
        if (deposit.notify3Days) add("3д")
        if (deposit.notify1Day) add("1д")
        if (deposit.notifyOnDay) add("в день")
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (deposit.isClosed) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("deposit_item_${deposit.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(bankColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = BankPresets.shortCodeForBank(deposit.bankName),
                            style = MaterialTheme.typography.labelLarge,
                            color = bankColor
                        )
                    }
                    Column {
                        Text(
                            text = deposit.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(deposit.bankName)
                                if (deposit.ownerLabel.isNotBlank()) append(" • ${deposit.ownerLabel}")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = MoneyFormatter.formatRateBps(deposit.annualRateBps),
                            style = MoneyTextStyles.small,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Редактировать вклад", modifier = Modifier.size(18.dp))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = MoneyFormatter.formatKopecks(deposit.principalKopecks),
                        style = MoneyTextStyles.large
                    )
                    Text(
                        text = calc.payoutMode.titleRu,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "+${MoneyFormatter.formatKopecks(calc.projectedProfitKopecks)}",
                        style = MoneyTextStyles.medium,
                        color = financeColors.income
                    )
                    Text(
                        text = "к ${calc.endDate.formatShortRu()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Term timeline progress bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    progress = { calc.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (calc.daysRemaining <= 7 && !deposit.isClosed) financeColors.warning
                    else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Старт: ${calc.startDate.formatNumeric()}",
                        style = MoneyTextStyles.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = when {
                            deposit.isClosed -> "Закрыт"
                            calc.daysRemaining <= 0 -> "Срок истёк!"
                            else -> "Осталось ${MoneyFormatter.formatDaysRu(calc.daysRemaining)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (calc.daysRemaining <= 7 && !deposit.isClosed) financeColors.warning
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Финиш: ${calc.endDate.formatNumeric()}",
                        style = MoneyTextStyles.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (reminderBadges.isNotEmpty()) {
                            "Напоминания: ${reminderBadges.joinToString(" · ")}"
                        } else {
                            "Без уведомлений"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onToggleClosed,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text(if (deposit.isClosed) "Возобновить" else "Закрыть вклад")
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
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(38.dp)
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
