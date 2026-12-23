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
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CategoryEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.BankPresets
import com.example.domain.CalendarDate
import com.example.domain.MoneyFormatter
import com.example.domain.PaymentScheduleEvent
import com.example.telemetry.AppTelemetry
import com.example.ui.BalanceUiState
import com.example.ui.components.CategoryIcons
import com.example.ui.theme.HeroCardBorder
import com.example.ui.theme.HeroCardChipBg
import com.example.ui.theme.HeroCardCoral
import com.example.ui.theme.HeroCardDivider
import com.example.ui.theme.HeroCardEmerald
import com.example.ui.theme.HeroCardGradEnd
import com.example.ui.theme.HeroCardGradMid
import com.example.ui.theme.HeroCardGradStart
import com.example.ui.theme.HeroCardMuted
import com.example.ui.theme.HeroCardOnSurface
import com.example.ui.theme.HeroCardSurface
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.MoneyTextStyles

@Composable
fun OverviewScreen(
    uiState: BalanceUiState,
    onQuickAddClick: () -> Unit,
    onAddAccountClick: (preselectedBank: String?) -> Unit,
    onOpenScheduleClick: () -> Unit,
    onEditTransaction: (TransactionEntity) -> Unit,
    onDeleteTransaction: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedTypeFilter by remember { mutableStateOf<String?>(null) }
    var selectedAccountFilter by remember { mutableStateOf<Long?>(null) }
    var accountGroupFilter by remember { mutableStateOf<String?>(null) } // null = all, "OWN", "CREDIT"
    var inspectTransaction by remember { mutableStateOf<TransactionEntity?>(null) }

    LaunchedEffect(uiState.activeAccounts) {
        if (selectedAccountFilter != null && uiState.activeAccounts.none { it.id == selectedAccountFilter }) {
            selectedAccountFilter = null
        }
    }

    val accountMap = remember(uiState.allAccounts) { uiState.allAccounts.associateBy { it.id } }
    val categoryMap = remember(uiState.categories) { uiState.categories.associateBy { it.id } }

    val filteredTransactions = remember(
        uiState.transactions,
        searchQuery,
        selectedTypeFilter,
        selectedAccountFilter,
        accountMap,
        categoryMap
    ) {
        uiState.transactions.filter { tx ->
            val matchesType = selectedTypeFilter == null || tx.type == selectedTypeFilter
            val matchesAcc = selectedAccountFilter == null ||
                tx.accountId == selectedAccountFilter ||
                tx.targetAccountId == selectedAccountFilter
            val q = searchQuery.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                tx.note.lowercase().contains(q) ||
                MoneyFormatter.kopecksToEditableString(tx.amountKopecks).contains(q) ||
                (tx.categoryId?.let { categoryMap[it]?.name?.lowercase()?.contains(q) } == true) ||
                (accountMap[tx.accountId]?.name?.lowercase()?.contains(q) == true) ||
                (accountMap[tx.accountId]?.bankName?.lowercase()?.contains(q) == true) ||
                (tx.targetAccountId?.let { accountMap[it]?.name?.lowercase()?.contains(q) } == true) ||
                (tx.targetAccountId?.let { accountMap[it]?.bankName?.lowercase()?.contains(q) } == true)
            matchesType && matchesAcc && matchesQuery
        }
    }

    val groupedByDay = remember(filteredTransactions) {
        filteredTransactions.groupBy { CalendarDate.fromEpochMillis(it.timestampMillis) }
    }

    val urgentEvent = remember(uiState.scheduleEvents) {
        uiState.scheduleEvents.firstOrNull { it.daysUntil <= 14 }
    }

    val rankedAccounts = remember(uiState.usageRanked.allAccountsByUsage, uiState.activeAccounts) {
        uiState.usageRanked.allAccountsByUsage.ifEmpty { uiState.activeAccounts }
    }
    val hasDebitAccounts = remember(rankedAccounts) { rankedAccounts.any { it.type != AccountType.CREDIT } }
    val hasCreditAccounts = remember(rankedAccounts) { rankedAccounts.any { it.type == AccountType.CREDIT } }
    val displayedAccounts = remember(rankedAccounts, accountGroupFilter) {
        when (accountGroupFilter) {
            "OWN" -> rankedAccounts.filter { it.type != AccountType.CREDIT }
            "CREDIT" -> rankedAccounts.filter { it.type == AccountType.CREDIT }
            else -> rankedAccounts
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Compact header row
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "finnace",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = uiState.today.formatFullRu(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        searchVisible = !searchVisible
                        if (!searchVisible) searchQuery = ""
                        AppTelemetry.logEvent("overview_search_toggled", mapOf("visible" to searchVisible))
                    },
                    modifier = Modifier.testTag("overview_search_toggle")
                ) {
                    Icon(
                        imageVector = if (searchVisible) Icons.Outlined.Close else Icons.Outlined.Search,
                        contentDescription = "Поиск операций"
                    )
                }
            }
            AnimatedVisibility(visible = searchVisible) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Поиск по категории, банку или заметке") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .testTag("overview_search_input")
                )
            }
        }

        // Hero Net Worth & Balance Card
        item(key = "hero_card") {
            HeroBalanceCard(
                ownFundsKopecks = uiState.ownFundsKopecks,
                depositsKopecks = uiState.totalDepositsKopecks,
                creditDebtKopecks = uiState.totalCreditDebtKopecks,
                netWorthKopecks = uiState.netWorthKopecks,
                monthIncomeKopecks = uiState.thisMonthIncomeKopecks,
                monthExpenseKopecks = uiState.thisMonthExpenseKopecks
            )
        }

        // Urgent key date banner (if credit payment or deposit maturity within 14 days)
        if (urgentEvent != null) {
            item(key = "urgent_banner") {
                UpcomingEventBanner(
                    event = urgentEvent,
                    onClick = onOpenScheduleClick
                )
            }
        }

        // Accounts / Banks horizontal carousel with Own vs Credit separation
        item(key = "accounts_section") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Счета и карты",
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (selectedAccountFilter != null) {
                        TextButton(
                            onClick = { selectedAccountFilter = null },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("Показать все")
                        }
                    } else {
                        TextButton(
                            onClick = { onAddAccountClick(null) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.testTag("overview_add_account_text_btn")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Добавить")
                        }
                    }
                }

                if (hasDebitAccounts && hasCreditAccounts) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = accountGroupFilter == null,
                            onClick = { accountGroupFilter = null },
                            label = { Text("Все (${rankedAccounts.size})") }
                        )
                        FilterChip(
                            selected = accountGroupFilter == "OWN",
                            onClick = { accountGroupFilter = "OWN" },
                            label = { Text("Свои (${rankedAccounts.count { it.type != AccountType.CREDIT }})") }
                        )
                        FilterChip(
                            selected = accountGroupFilter == "CREDIT",
                            onClick = { accountGroupFilter = "CREDIT" },
                            label = { Text("Кредитки (${rankedAccounts.count { it.type == AccountType.CREDIT }})") }
                        )
                    }
                }

                if (uiState.activeAccounts.isEmpty()) {
                    EmptyAccountsSetupCard(onPickBank = onAddAccountClick)
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(end = 6.dp)
                    ) {
                        items(displayedAccounts, key = { it.id }) { account ->
                            AccountCompactCard(
                                account = account,
                                selected = selectedAccountFilter == account.id,
                                onClick = {
                                    selectedAccountFilter = if (selectedAccountFilter == account.id) {
                                        null
                                    } else {
                                        account.id
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        // Transaction Type filters
        item(key = "tx_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Операции",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${filteredTransactions.size} шт.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedTypeFilter == null,
                            onClick = {
                                selectedTypeFilter = null
                                AppTelemetry.logEvent("overview_filter_changed", mapOf("type_filter" to "ALL"))
                            },
                            label = { Text("Все") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedTypeFilter == TransactionType.EXPENSE,
                            onClick = {
                                selectedTypeFilter = TransactionType.EXPENSE
                                AppTelemetry.logEvent("overview_filter_changed", mapOf("type_filter" to TransactionType.EXPENSE))
                            },
                            label = { Text("Расходы") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedTypeFilter == TransactionType.INCOME,
                            onClick = {
                                selectedTypeFilter = TransactionType.INCOME
                                AppTelemetry.logEvent("overview_filter_changed", mapOf("type_filter" to TransactionType.INCOME))
                            },
                            label = { Text("Доходы") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedTypeFilter == TransactionType.TRANSFER,
                            onClick = {
                                selectedTypeFilter = TransactionType.TRANSFER
                                AppTelemetry.logEvent("overview_filter_changed", mapOf("type_filter" to TransactionType.TRANSFER))
                            },
                            label = { Text("Переводы") }
                        )
                    }
                }
            }
        }

        // Transactions grouped by date or clean empty state
        if (groupedByDay.isEmpty()) {
            item(key = "empty_txs") {
                EmptyTransactionsCard(
                    hasAccounts = uiState.activeAccounts.isNotEmpty(),
                    onActionClick = {
                        if (uiState.activeAccounts.isEmpty()) onAddAccountClick(null) else onQuickAddClick()
                    }
                )
            }
        } else {
            groupedByDay.forEach { (date, dayTxs) ->
                item(key = "day_header_${date.toEpochDay()}") {
                    val dayExpense = dayTxs
                        .filter { it.type == TransactionType.EXPENSE }
                        .sumOf { it.amountKopecks }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = date.formatRelativeRu(uiState.today),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (dayExpense > 0L) {
                            Text(
                                text = "−${MoneyFormatter.formatKopecks(dayExpense)}",
                                style = MoneyTextStyles.caption,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item(key = "day_group_${date.toEpochDay()}") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            dayTxs.forEachIndexed { index, tx ->
                                TransactionRowItem(
                                    tx = tx,
                                    account = accountMap[tx.accountId],
                                    targetAccount = tx.targetAccountId?.let { accountMap[it] },
                                    category = tx.categoryId?.let { categoryMap[it] },
                                    onClick = {
                                        inspectTransaction = tx
                                        AppTelemetry.logEvent(
                                            "tx_inspected",
                                            mapOf(
                                                "tx_id" to tx.id,
                                                "type" to tx.type,
                                                "amount_rub" to AppTelemetry.formatRubles(tx.amountKopecks)
                                            )
                                        )
                                    }
                                )
                                if (index < dayTxs.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    inspectTransaction?.let { tx ->
        val acc = accountMap[tx.accountId]
        val targetAcc = tx.targetAccountId?.let { accountMap[it] }
        val cat = tx.categoryId?.let { categoryMap[it] }
        AlertDialog(
            onDismissRequest = { inspectTransaction = null },
            title = {
                Text(
                    text = when (tx.type) {
                        TransactionType.TRANSFER -> "Перевод между счетами"
                        TransactionType.INCOME -> cat?.name ?: "Доход"
                        else -> cat?.name ?: "Расход"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = MoneyFormatter.formatKopecks(tx.amountKopecks, alwaysShowKopecks = true),
                        style = MoneyTextStyles.large,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Дата: ${CalendarDate.fromEpochMillis(tx.timestampMillis).formatFullRu()}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (tx.type == TransactionType.TRANSFER) {
                            "Счёт: ${acc?.name ?: "—"} → ${targetAcc?.name ?: "—"}"
                        } else {
                            "Банк/счёт: ${acc?.bankName ?: ""} • ${acc?.name ?: "—"}"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (tx.note.isNotBlank()) {
                        Text(
                            text = "Комментарий: ${tx.note}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            onDeleteTransaction(tx.id)
                            inspectTransaction = null
                        },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.testTag("tx_delete_confirm_btn")
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Удалить")
                    }
                    Button(
                        onClick = {
                            val toEdit = tx
                            inspectTransaction = null
                            onEditTransaction(toEdit)
                        },
                        modifier = Modifier.testTag("tx_edit_confirm_btn")
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Изменить")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectTransaction = null }) {
                    Text("Закрыть")
                }
            }
        )
    }
}

@Composable
private fun HeroBalanceCard(
    ownFundsKopecks: Long,
    depositsKopecks: Long,
    creditDebtKopecks: Long,
    netWorthKopecks: Long,
    monthIncomeKopecks: Long,
    monthExpenseKopecks: Long
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = HeroCardSurface,
        border = BorderStroke(1.dp, HeroCardBorder),
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hero_balance_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            HeroCardGradStart,
                            HeroCardGradMid,
                            HeroCardGradEnd
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column {
                        Text(
                            text = "Собственные средства",
                            style = MaterialTheme.typography.labelMedium,
                            color = HeroCardMuted
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = MoneyFormatter.formatKopecks(ownFundsKopecks),
                            style = MoneyTextStyles.large,
                            color = HeroCardOnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("hero_own_funds_text")
                        )
                    }
                    if (depositsKopecks > 0L || creditDebtKopecks > 0L) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = HeroCardChipBg,
                            border = BorderStroke(1.dp, HeroCardBorder)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    text = "Чистый капитал",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HeroCardMuted
                                )
                                Text(
                                    text = MoneyFormatter.formatCompactKopecks(netWorthKopecks),
                                    style = MoneyTextStyles.small,
                                    color = if (netWorthKopecks < 0L) HeroCardCoral else HeroCardEmerald,
                                    modifier = Modifier.testTag("hero_net_worth_text")
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = HeroCardDivider)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HeroMetricItem(
                        label = "Доход / мес",
                        value = "+${MoneyFormatter.formatCompactKopecks(monthIncomeKopecks)}",
                        valueColor = HeroCardEmerald
                    )
                    HeroMetricItem(
                        label = "Расход / мес",
                        value = "−${MoneyFormatter.formatCompactKopecks(monthExpenseKopecks)}",
                        valueColor = HeroCardCoral
                    )
                    if (depositsKopecks > 0L && creditDebtKopecks > 0L) {
                        HeroMetricItem(
                            label = "Вклады",
                            value = MoneyFormatter.formatCompactKopecks(depositsKopecks),
                            valueColor = HeroCardOnSurface
                        )
                    } else {
                        HeroMetricItem(
                            label = if (creditDebtKopecks > 0L) "Кредитки" else "Вклады",
                            value = if (creditDebtKopecks > 0L) {
                                "−${MoneyFormatter.formatCompactKopecks(creditDebtKopecks)}"
                            } else {
                                MoneyFormatter.formatCompactKopecks(depositsKopecks)
                            },
                            valueColor = if (creditDebtKopecks > 0L) HeroCardCoral else HeroCardOnSurface
                        )
                    }
                }
                if (depositsKopecks > 0L && creditDebtKopecks > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Долг по кредитным картам",
                            style = MaterialTheme.typography.labelSmall,
                            color = HeroCardMuted
                        )
                        Text(
                            text = "−${MoneyFormatter.formatCompactKopecks(creditDebtKopecks)}",
                            style = MoneyTextStyles.small,
                            color = HeroCardCoral
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetricItem(
    label: String,
    value: String,
    valueColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = HeroCardMuted
        )
        Text(
            text = value,
            style = MoneyTextStyles.small,
            color = valueColor
        )
    }
}

@Composable
private fun UpcomingEventBanner(
    event: PaymentScheduleEvent,
    onClick: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val tint = when (event.type) {
        com.example.domain.ScheduleEventType.CREDIT_GRACE_END -> financeColors.expense
        com.example.domain.ScheduleEventType.CREDIT_MIN_PAYMENT -> financeColors.warning
        com.example.domain.ScheduleEventType.DEPOSIT_MATURITY -> financeColors.income
        com.example.domain.ScheduleEventType.SAVINGS_PAYOUT -> financeColors.interestPayout
        com.example.domain.ScheduleEventType.SAVINGS_PROMO_END -> financeColors.promoEnd
        com.example.domain.ScheduleEventType.SAVINGS_PLANNED_END -> MaterialTheme.colorScheme.primary
    }
    val bg = tint.copy(alpha = 0.1f)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("overview_upcoming_event_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.NotificationsActive,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${event.type.labelRu}: ${event.title}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val whenText = if (event.daysUntil < 0) {
                    "Просрочено на ${MoneyFormatter.formatDaysRu(-event.daysUntil)}"
                } else {
                    event.date.formatRelativeRu()
                }
                Text(
                    text = "$whenText · ${MoneyFormatter.formatKopecks(event.amountKopecks)}",
                    style = MoneyTextStyles.caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = "Открыть график",
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun AccountCompactCard(
    account: AccountEntity,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bankColor = Color(account.colorHex)
    val isCredit = account.type == AccountType.CREDIT
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .width(146.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("overview_account_card_${account.id}")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(bankColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = BankPresets.shortCodeForBank(account.bankName),
                        style = MaterialTheme.typography.labelSmall,
                        color = bankColor
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account.name,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isCredit) "${account.bankName} · кред." else account.bankName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column {
                Text(
                    text = if (isCredit) "Доступно" else AccountType.labelRu(account.type),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = MoneyFormatter.formatKopecks(account.balanceKopecks),
                    style = MoneyTextStyles.small,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EmptyAccountsSetupCard(
    onPickBank: (String?) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Добавьте ваши банки для быстрого учёта",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = "Выберите банк ниже — вы укажете реальный остаток до копейки.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(BankPresets.russianBanks.filter { it.bankName != "Другой банк" }, key = { it.bankName }) { preset ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPickBank(preset.bankName) }
                            .testTag("quick_bank_setup_${preset.shortCode}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(Color(preset.colorHex))
                            )
                            Text(preset.bankName, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyTransactionsCard(
    hasAccounts: Boolean,
    onActionClick: () -> Unit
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
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.AccountBalanceWallet,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = "Пока нет записей",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = if (hasAccounts) {
                    "Нажмите «+» внизу, чтобы записать первый расход или доход за пару секунд."
                } else {
                    "Создайте свой первый счёт или карту, и сразу можно вести точный учёт."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onActionClick,
                modifier = Modifier.testTag("empty_state_primary_action")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (hasAccounts) "Записать операцию" else "Добавить счёт")
            }
        }
    }
}

@Composable
private fun TransactionRowItem(
    tx: TransactionEntity,
    account: AccountEntity?,
    targetAccount: AccountEntity?,
    category: CategoryEntity?,
    onClick: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val isTransfer = tx.type == TransactionType.TRANSFER
    val isIncome = tx.type == TransactionType.INCOME

    val iconTint = when {
        isTransfer -> financeColors.transfer
        category != null -> Color(category.colorHex)
        isIncome -> financeColors.income
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val amountColor = when {
        isTransfer -> financeColors.transfer
        isIncome -> financeColors.income
        else -> MaterialTheme.colorScheme.onSurface
    }
    val title = when {
        isTransfer -> "Перевод: ${account?.name ?: "Счёт"} → ${targetAccount?.name ?: "Счёт"}"
        category != null -> category.name
        isIncome -> "Доход"
        else -> "Расход"
    }
    val subtitle = buildString {
        if (!isTransfer) {
            append(account?.let { "${it.bankName} • ${it.name}" } ?: "Счёт")
        } else {
            val srcBank = account?.bankName.orEmpty()
            val dstBank = targetAccount?.bankName.orEmpty()
            if (srcBank.isNotEmpty() && dstBank.isNotEmpty()) {
                append("$srcBank → $dstBank")
            } else {
                append(srcBank.ifEmpty { dstBank })
            }
        }
        if (tx.note.isNotBlank()) {
            if (isNotEmpty()) append(" • ")
            append(tx.note)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag("tx_row_${tx.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isTransfer) Icons.Outlined.SwapHoriz
                else CategoryIcons.forKey(category?.iconKey ?: "category"),
                contentDescription = title,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val formatted = when (tx.type) {
            TransactionType.INCOME -> "+${MoneyFormatter.formatKopecks(tx.amountKopecks)}"
            TransactionType.EXPENSE -> "−${MoneyFormatter.formatKopecks(tx.amountKopecks)}"
            else -> MoneyFormatter.formatKopecks(tx.amountKopecks)
        }
        Text(
            text = formatted,
            style = MoneyTextStyles.small,
            color = amountColor,
            maxLines = 1
        )
    }
}
