package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CategoryEntity
import com.example.data.local.TransactionType
import com.example.domain.CalendarDate
import com.example.domain.MoneyFormatter
import com.example.telemetry.AppTelemetry
import com.example.ui.QuickAddPrefill
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.MoneyTextStyles

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickTransactionSheet(
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    prefill: QuickAddPrefill,
    today: CalendarDate = CalendarDate.today(),
    onDismiss: () -> Unit,
    onRequestCreateAccount: () -> Unit,
    onSubmit: (
        editingTransactionId: Long?,
        type: String,
        amountKopecks: Long,
        accountId: Long,
        targetAccountId: Long?,
        categoryId: Long?,
        date: CalendarDate,
        note: String
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val financeColors = LocalFinanceColors.current
    val haptic = LocalHapticFeedback.current
    val isEditing = prefill.editingTransactionId != null

    // If user clicked "Pay credit card" via transfer but only has 1 account (that credit card),
    // smoothly fall back to INCOME on that credit card so they can still log the repayment.
    val onlyTargetAccountExists = prefill.type == TransactionType.TRANSFER &&
        prefill.targetAccountId != null &&
        accounts.none { it.id != prefill.targetAccountId }

    var txType by remember(prefill) {
        mutableStateOf(
            if (onlyTargetAccountExists) TransactionType.INCOME else prefill.type
        )
    }
    var expression by remember(prefill) {
        mutableStateOf(
            prefill.amountKopecks?.takeIf { it > 0L }?.let {
                MoneyFormatter.kopecksToEditableString(it)
            } ?: ""
        )
    }
    var selectedAccountId by remember(prefill) {
        mutableStateOf(
            when {
                onlyTargetAccountExists -> prefill.targetAccountId
                prefill.sourceAccountId != null -> prefill.sourceAccountId
                prefill.type == TransactionType.TRANSFER && prefill.targetAccountId != null -> {
                    accounts.firstOrNull { it.id != prefill.targetAccountId && it.type != AccountType.CREDIT }?.id
                        ?: accounts.firstOrNull { it.id != prefill.targetAccountId }?.id
                }
                else -> {
                    accounts.firstOrNull { it.type != AccountType.CREDIT }?.id
                        ?: accounts.firstOrNull()?.id
                }
            }
        )
    }
    var selectedTargetAccountId by remember(prefill) {
        mutableStateOf(
            if (onlyTargetAccountExists) {
                null
            } else {
                prefill.targetAccountId
                    ?: accounts.firstOrNull { it.id != selectedAccountId }?.id
            }
        )
    }

    val filteredCategories = remember(categories, txType) {
        val targetType = if (txType == TransactionType.INCOME) TransactionType.INCOME else TransactionType.EXPENSE
        categories.filter { it.type == targetType }
    }
    var selectedCategoryId by remember(prefill, txType) {
        mutableStateOf(
            prefill.categoryId?.takeIf { id -> filteredCategories.any { it.id == id } }
                ?: filteredCategories.firstOrNull()?.id
        )
    }
    var selectedDate by remember(prefill, today) { mutableStateOf(prefill.date ?: today) }
    var showDatePicker by remember { mutableStateOf(false) }
    var note by remember(prefill) { mutableStateOf(prefill.note) }

    LaunchedEffect(accounts, txType) {
        if (selectedAccountId == null || accounts.none { it.id == selectedAccountId }) {
            selectedAccountId = accounts.firstOrNull { it.type != AccountType.CREDIT }?.id
                ?: accounts.firstOrNull()?.id
        }
        if (txType == TransactionType.TRANSFER) {
            if (selectedTargetAccountId == null ||
                selectedTargetAccountId == selectedAccountId ||
                accounts.none { it.id == selectedTargetAccountId }
            ) {
                selectedTargetAccountId = accounts.firstOrNull { it.id != selectedAccountId }?.id
            }
        }
    }

    LaunchedEffect(filteredCategories) {
        if (selectedCategoryId == null || filteredCategories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = filteredCategories.firstOrNull()?.id
        }
    }

    val strictEvaluatedKopecks = remember(expression) {
        MoneyFormatter.evaluateExpressionToKopecks(expression, allowTrailingOperator = false)
    }
    val previewEvaluatedKopecks = remember(expression) {
        MoneyFormatter.evaluateExpressionToKopecks(expression, allowTrailingOperator = true)
    }
    val isValidAmount = (strictEvaluatedKopecks ?: 0L) > 0L
    val isNonPositiveError = expression.isNotEmpty() &&
        strictEvaluatedKopecks != null &&
        strictEvaluatedKopecks <= 0L
    val canSubmit = isValidAmount &&
        selectedAccountId != null &&
        (txType != TransactionType.TRANSFER || (selectedTargetAccountId != null && selectedTargetAccountId != selectedAccountId))

    val accentColor = when (txType) {
        TransactionType.INCOME -> financeColors.income
        TransactionType.TRANSFER -> financeColors.transfer
        else -> financeColors.expense
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            if (isEditing) {
                Text(
                    text = "Редактирование операции",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            // Top bar: Type selector + close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    TxTypePill(
                        label = "Расход",
                        selected = txType == TransactionType.EXPENSE,
                        accent = financeColors.expense,
                        tag = "tx_type_expense",
                        onClick = {
                            txType = TransactionType.EXPENSE
                            AppTelemetry.logEvent("tx_type_switched", mapOf("type" to TransactionType.EXPENSE))
                        }
                    )
                    TxTypePill(
                        label = "Доход",
                        selected = txType == TransactionType.INCOME,
                        accent = financeColors.income,
                        tag = "tx_type_income",
                        onClick = {
                            txType = TransactionType.INCOME
                            AppTelemetry.logEvent("tx_type_switched", mapOf("type" to TransactionType.INCOME))
                        }
                    )
                    TxTypePill(
                        label = "Перевод",
                        selected = txType == TransactionType.TRANSFER,
                        accent = financeColors.transfer,
                        tag = "tx_type_transfer",
                        onClick = {
                            txType = TransactionType.TRANSFER
                            AppTelemetry.logEvent("tx_type_switched", mapOf("type" to TransactionType.TRANSFER))
                        }
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("quick_add_close")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Закрыть"
                    )
                }
            }

            if (onlyTargetAccountExists && txType == TransactionType.INCOME) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Прямое пополнение кредитки (добавьте дебетовый счёт, чтобы переводить с него)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(10.dp))

            // Amount display card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isNonPositiveError) MaterialTheme.colorScheme.error else accentColor.copy(alpha = 0.35f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    val hasOperator = expression.drop(1).any { it == '+' || it == '-' }
                    if (hasOperator) {
                        Text(
                            text = expression,
                            style = MoneyTextStyles.small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val displayAmount = when {
                        expression.isEmpty() -> "0 ₽"
                        previewEvaluatedKopecks != null -> MoneyFormatter.formatKopecks(
                            previewEvaluatedKopecks,
                            alwaysShowKopecks = expression.contains(',') || expression.contains('.')
                        )
                        else -> "$expression ₽"
                    }
                    Text(
                        text = displayAmount,
                        style = MoneyTextStyles.hero,
                        color = when {
                            expression.isEmpty() -> MaterialTheme.colorScheme.onSurfaceVariant
                            isNonPositiveError -> MaterialTheme.colorScheme.error
                            else -> accentColor
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("quick_add_amount_display")
                    )
                    if (isNonPositiveError) {
                        Text(
                            text = "Сумма должна быть больше 0 ₽",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Bank / Account Selector
            if (accounts.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Сначала добавьте хотя бы один банк или счёт",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onRequestCreateAccount,
                            modifier = Modifier.testTag("quick_add_create_account_btn")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Счёт")
                        }
                    }
                }
            } else {
                Text(
                    text = if (txType == TransactionType.TRANSFER) "Откуда (банк / счёт)" else "Банк / счёт",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 8.dp)
                ) {
                    items(accounts, key = { it.id }) { account ->
                        AccountSelectorChip(
                            account = account,
                            selected = account.id == selectedAccountId,
                            onClick = {
                                selectedAccountId = account.id
                                if (selectedTargetAccountId == account.id) {
                                    selectedTargetAccountId = accounts.firstOrNull { it.id != account.id }?.id
                                }
                            }
                        )
                    }
                }

                if (txType == TransactionType.TRANSFER) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Куда (счёт или погашение кредитки)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    val targetCandidates = accounts.filter { it.id != selectedAccountId }
                    if (targetCandidates.isEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Добавьте второй счёт для переводов",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = onRequestCreateAccount) {
                                Text("Добавить")
                            }
                        }
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(end = 8.dp)
                        ) {
                            items(targetCandidates, key = { it.id }) { target ->
                                AccountSelectorChip(
                                    account = target,
                                    selected = target.id == selectedTargetAccountId,
                                    onClick = { selectedTargetAccountId = target.id }
                                )
                            }
                        }
                    }
                }
            }

            // Categories Row (for Expense & Income)
            if (txType != TransactionType.TRANSFER) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (txType == TransactionType.EXPENSE) "На что (категория)" else "Источник дохода",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 8.dp)
                ) {
                    items(filteredCategories, key = { it.id }) { cat ->
                        val isSelected = cat.id == selectedCategoryId
                        val catColor = Color(cat.colorHex)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) catColor.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) catColor else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { selectedCategoryId = cat.id }
                                .testTag("category_chip_${cat.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = CategoryIcons.forKey(cat.iconKey),
                                    contentDescription = cat.name,
                                    tint = catColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Date selector chips: Today / Yesterday / Custom Calendar Date
            val yesterday = remember(today) { today.plusDays(-1) }
            val isCustomDate = selectedDate != today && selectedDate != yesterday
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedDate == today,
                    onClick = {
                        selectedDate = today
                        AppTelemetry.logEvent("tx_date_selected", mapOf("source" to "today", "date" to today.formatNumeric()))
                    },
                    label = { Text("Сегодня") },
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    modifier = Modifier.testTag("tx_date_today")
                )
                FilterChip(
                    selected = selectedDate == yesterday,
                    onClick = {
                        selectedDate = yesterday
                        AppTelemetry.logEvent("tx_date_selected", mapOf("source" to "yesterday", "date" to yesterday.formatNumeric()))
                    },
                    label = { Text("Вчера") },
                    modifier = Modifier.testTag("tx_date_yesterday")
                )
                FilterChip(
                    selected = isCustomDate,
                    onClick = { showDatePicker = true },
                    label = {
                        Text(
                            text = if (isCustomDate) {
                                if (selectedDate.year == today.year) selectedDate.formatShortRu()
                                else selectedDate.formatNumeric()
                            } else {
                                "Дата"
                            },
                            maxLines = 1
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.CalendarMonth,
                            contentDescription = "Выбрать дату в календаре",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("tx_date_custom_picker")
                )
            }

            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = { Text("Комментарий (необязательно)", maxLines = 1) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quick_add_note_input")
            )

            Spacer(Modifier.height(12.dp))

            // Fast precision keypad (supports +, -, decimal comma)
            NumericCalculatorPad(
                onKeyPress = { key ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    expression = applyKeypadKey(expression, key)
                },
                onBackspace = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (expression.isNotEmpty()) expression = expression.dropLast(1)
                },
                onConfirm = {
                    val amount = strictEvaluatedKopecks
                    val accId = selectedAccountId
                    if (amount == null || amount <= 0L || accId == null || !canSubmit) {
                        AppTelemetry.logEvent(
                            "tx_validation_blocked",
                            mapOf(
                                "expression" to expression,
                                "evaluated_kopecks" to amount,
                                "has_account" to (accId != null),
                                "tx_type" to txType
                            )
                        )
                        return@NumericCalculatorPad
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSubmit(
                        prefill.editingTransactionId,
                        txType,
                        amount,
                        accId,
                        selectedTargetAccountId,
                        selectedCategoryId,
                        selectedDate,
                        note
                    )
                },
                canConfirm = canSubmit,
                confirmColor = accentColor
            )
        }
    }

    if (showDatePicker) {
        FinnaceDatePickerDialog(
            initialDate = selectedDate,
            onDismiss = { showDatePicker = false },
            onDateSelected = { picked ->
                selectedDate = picked
                showDatePicker = false
                AppTelemetry.logEvent("tx_date_selected", mapOf("source" to "calendar", "date" to picked.formatNumeric()))
            }
        )
    }
}

@Composable
private fun TxTypePill(
    label: String,
    selected: Boolean,
    accent: Color,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AccountSelectorChip(
    account: AccountEntity,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bankColor = Color(account.colorHex)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("account_chip_${account.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(bankColor)
            )
            Column {
                Text(
                    text = account.name,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${account.bankName} • ${MoneyFormatter.formatKopecks(account.balanceKopecks)}",
                    style = MoneyTextStyles.caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun NumericCalculatorPad(
    onKeyPress: (String) -> Unit,
    onBackspace: () -> Unit,
    onConfirm: () -> Unit,
    canConfirm: Boolean,
    confirmColor: Color
) {
    val rows = listOf(
        listOf("7", "8", "9", "⌫"),
        listOf("4", "5", "6", "+"),
        listOf("1", "2", "3", "-"),
        listOf(",", "0", "00", "✓")
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { rowKeys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowKeys.forEach { key ->
                    when (key) {
                        "⌫" -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(onClick = onBackspace)
                                    .testTag("keypad_backspace")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.Backspace,
                                        contentDescription = "Стереть",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        "✓" -> {
                            Button(
                                onClick = onConfirm,
                                enabled = canConfirm,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = confirmColor,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("quick_add_submit_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Сохранить операцию"
                                )
                            }
                        }
                        else -> {
                            val isOperator = key == "+" || key == "-"
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isOperator) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onKeyPress(key) }
                                    .testTag("keypad_$key")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = key,
                                        style = MoneyTextStyles.large.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isOperator) MaterialTheme.colorScheme.onSecondaryContainer
                                        else MaterialTheme.colorScheme.onSurface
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

internal fun applyKeypadKey(current: String, key: String): String {
    if (current.length >= 22) return current
    return when (key) {
        "+", "-" -> {
            if (current.isEmpty()) return current
            val last = current.last()
            if (last == '+' || last == '-' || last == ',') {
                current.dropLast(1) + key
            } else {
                current + key
            }
        }
        "," -> {
            val activeSegment = current.substringAfterLast('+').substringAfterLast('-')
            when {
                activeSegment.contains(',') -> current
                activeSegment.isEmpty() -> current + "0,"
                else -> current + ","
            }
        }
        else -> {
            val activeSegment = current.substringAfterLast('+').substringAfterLast('-')
            // Limit fractional digits to 2 kopeck places
            if (activeSegment.contains(',')) {
                val frac = activeSegment.substringAfter(',')
                if (frac.length >= 2) return current
                val append = if (key == "00" && frac.length == 1) "0" else key
                return current + append
            }
            if (activeSegment == "0") {
                return if (key == "0" || key == "00") current else current.dropLast(1) + key
            }
            if (activeSegment.isEmpty() && key == "00") {
                return current + "0"
            }
            current + key
        }
    }
}
