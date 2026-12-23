package com.example.ui.components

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DepositEntity
import com.example.domain.BankPresets
import com.example.domain.CalendarDate
import com.example.domain.DepositCalculator
import com.example.domain.DepositPayoutMode
import com.example.domain.DepositProductType
import com.example.domain.MoneyFormatter
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.MoneyTextStyles

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DepositEditorSheet(
    existingDeposit: DepositEntity?,
    onDismiss: () -> Unit,
    onDelete: ((Long) -> Unit)? = null,
    onSave: (DepositEntity) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val financeColors = LocalFinanceColors.current
    val bankList = remember { BankPresets.russianBanks.filter { it.bankName != "Наличные" } }

    val today = remember { CalendarDate.today() }
    val initialProductType = remember(existingDeposit) {
        existingDeposit?.let { DepositProductType.fromKey(it.productType) } ?: DepositProductType.DEPOSIT
    }
    var productType by remember { mutableStateOf(initialProductType) }

    val existingIsCustomBank = existingDeposit != null && bankList.none { it.bankName == existingDeposit.bankName }
    var selectedBank by remember {
        mutableStateOf(
            when {
                existingDeposit == null -> bankList.first().bankName
                existingIsCustomBank -> "Другой банк"
                else -> existingDeposit.bankName
            }
        )
    }
    var customBank by remember {
        mutableStateOf(if (existingIsCustomBank) existingDeposit.bankName else "")
    }

    var showStartDatePicker by remember { mutableStateOf(false) }
    var showEndDatePicker by remember { mutableStateOf(false) }
    var showPromoEndDatePicker by remember { mutableStateOf(false) }
    var showPlannedEndDatePicker by remember { mutableStateOf(false) }

    var title by remember {
        mutableStateOf(
            existingDeposit?.title ?: if (initialProductType.isSavings) "Накопительный счёт" else "Вклад"
        )
    }
    var principalText by remember {
        mutableStateOf(existingDeposit?.let { MoneyFormatter.kopecksToEditableString(it.principalKopecks) } ?: "")
    }
    var rateText by remember {
        mutableStateOf(
            existingDeposit?.let { formatBpsForInput(it.annualRateBps) } ?: "19"
        )
    }

    val initialStartDate = remember(existingDeposit) {
        existingDeposit?.let { CalendarDate.fromEpochDay(it.startEpochDay) } ?: today
    }
    val initialEndDate = remember(existingDeposit) {
        existingDeposit?.let { CalendarDate.fromEpochDay(it.endEpochDay) } ?: today.plusMonths(6)
    }
    var startDateText by remember { mutableStateOf(initialStartDate.formatNumeric()) }
    var endDateText by remember { mutableStateOf(initialEndDate.formatNumeric()) }
    var termDaysText by remember {
        mutableStateOf(initialStartDate.daysUntil(initialEndDate).coerceAtLeast(1).toString())
    }

    var payoutMode by remember {
        mutableStateOf(
            existingDeposit?.let { DepositPayoutMode.fromKey(it.payoutMode) } ?: DepositPayoutMode.END_OF_TERM
        )
    }

    // Savings account specific state
    var payoutDayText by remember {
        mutableStateOf((existingDeposit?.payoutDay ?: 31).coerceIn(1, 31).toString())
    }
    var capitalizationEnabled by remember {
        mutableStateOf(existingDeposit?.capitalizationEnabled ?: true)
    }
    var promoEnabled by remember {
        mutableStateOf(existingDeposit?.promoRateBps?.let { it > 0 } == true && existingDeposit.promoEndEpochDay != null)
    }
    var promoRateText by remember {
        mutableStateOf(
            existingDeposit?.promoRateBps?.takeIf { it > 0 }?.let { formatBpsForInput(it) } ?: "21"
        )
    }
    var promoEndDateText by remember {
        mutableStateOf(
            existingDeposit?.promoEndEpochDay?.let { CalendarDate.fromEpochDay(it).formatNumeric() }
                ?: today.plusDays(60).formatNumeric()
        )
    }
    var plannedEndDateText by remember {
        mutableStateOf(
            existingDeposit?.plannedEndEpochDay?.let { CalendarDate.fromEpochDay(it).formatNumeric() } ?: ""
        )
    }
    var excludeFromLiquidityBuffer by remember {
        mutableStateOf(existingDeposit?.excludeFromLiquidityBuffer ?: false)
    }

    var note by remember { mutableStateOf(existingDeposit?.note ?: "") }
    var notify7Days by remember { mutableStateOf(existingDeposit?.notify7Days ?: true) }
    var notify3Days by remember { mutableStateOf(existingDeposit?.notify3Days ?: true) }
    var notify1Day by remember { mutableStateOf(existingDeposit?.notify1Day ?: true) }
    var notifyOnDay by remember { mutableStateOf(existingDeposit?.notifyOnDay ?: true) }

    val effectiveBank = if (selectedBank == "Другой банк") customBank.trim() else selectedBank
    val parsedPrincipal = MoneyFormatter.parseRublesToKopecks(principalText)
    val parsedRateBps = MoneyFormatter.parseRateToBps(rateText)
    val parsedStart = CalendarDate.parseNumeric(startDateText)
    val parsedEnd = CalendarDate.parseNumeric(endDateText)
    val parsedTermDays = termDaysText.toIntOrNull()
    val parsedPayoutDay = payoutDayText.toIntOrNull()?.takeIf { it in 1..31 }
    val parsedPromoRateBps = if (promoEnabled) MoneyFormatter.parseRateToBps(promoRateText) else null
    val parsedPromoEnd = if (promoEnabled) CalendarDate.parseNumeric(promoEndDateText) else null
    val parsedPlannedEnd = if (plannedEndDateText.isBlank()) null else CalendarDate.parseNumeric(plannedEndDateText)
    val plannedEndValid = plannedEndDateText.isBlank() || parsedPlannedEnd != null

    val isSavings = productType.isSavings
    val depositDatesValid = parsedStart != null && parsedEnd != null && parsedEnd > parsedStart
    val savingsFieldsValid = parsedStart != null &&
        parsedPayoutDay != null &&
        plannedEndValid &&
        (!promoEnabled || (parsedPromoRateBps != null && parsedPromoRateBps > 0 && parsedPromoEnd != null))

    val previewDepositProfit = remember(isSavings, parsedPrincipal, parsedRateBps, parsedStart, parsedEnd, payoutMode) {
        if (!isSavings &&
            parsedPrincipal != null && parsedPrincipal > 0L &&
            parsedRateBps != null &&
            parsedStart != null && parsedEnd != null && parsedEnd > parsedStart
        ) {
            DepositCalculator.calculateProfitKopecks(
                principalKopecks = parsedPrincipal,
                annualRateBps = parsedRateBps,
                startDate = parsedStart,
                endDate = parsedEnd,
                mode = payoutMode
            )
        } else {
            null
        }
    }

    val previewSavingsCalc = remember(
        isSavings,
        productType,
        parsedPrincipal,
        parsedRateBps,
        parsedStart,
        parsedPayoutDay,
        capitalizationEnabled,
        promoEnabled,
        parsedPromoRateBps,
        parsedPromoEnd
    ) {
        if (isSavings &&
            parsedPrincipal != null && parsedPrincipal >= 0L &&
            parsedRateBps != null &&
            parsedStart != null &&
            parsedPayoutDay != null
        ) {
            val draft = DepositEntity(
                id = existingDeposit?.id ?: 0L,
                bankName = effectiveBank.ifBlank { "Банк" },
                title = title.ifBlank { "Накопительный счёт" },
                ownerLabel = "",
                principalKopecks = parsedPrincipal,
                annualRateBps = parsedRateBps,
                startEpochDay = parsedStart.toEpochDay(),
                endEpochDay = parsedStart.plusMonths(1).toEpochDay(),
                payoutMode = if (capitalizationEnabled) {
                    DepositPayoutMode.MONTHLY_CAPITALIZATION.storageKey
                } else {
                    DepositPayoutMode.MONTHLY_PAYOUT.storageKey
                },
                productType = productType.storageKey,
                payoutDay = parsedPayoutDay,
                promoRateBps = if (promoEnabled) parsedPromoRateBps else null,
                promoEndEpochDay = if (promoEnabled) parsedPromoEnd?.toEpochDay() else null,
                capitalizationEnabled = capitalizationEnabled,
                plannedEndEpochDay = parsedPlannedEnd?.toEpochDay(),
                excludeFromLiquidityBuffer = excludeFromLiquidityBuffer
            )
            DepositCalculator.calculate(draft, today)
        } else {
            null
        }
    }

    val canSave = title.isNotBlank() &&
        effectiveBank.isNotBlank() &&
        parsedPrincipal != null &&
        (if (isSavings) parsedPrincipal >= 0L else parsedPrincipal > 0L) &&
        parsedRateBps != null && parsedRateBps >= 0 &&
        (if (isSavings) savingsFieldsValid else depositDatesValid)

    val sheetTitle = when {
        existingDeposit == null && isSavings -> "Новый накопительный счёт"
        existingDeposit == null -> "Новый вклад"
        isSavings -> "Редактировать счёт"
        else -> "Редактировать вклад"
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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = sheetTitle,
                    style = MaterialTheme.typography.headlineSmall
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Закрыть")
                }
            }

            // 1. VERY FIRST QUESTION: Product Type (Вклад / Ежедневный % / Мин. остаток)
            Text(
                text = "Что вы открываете?",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProductTypeOptionCard(
                    title = "Вклад",
                    subtitle = "Фикс. срок",
                    icon = Icons.Outlined.AccountBalance,
                    selected = productType == DepositProductType.DEPOSIT,
                    onClick = {
                        val wasDefault = title.isBlank() || title == "Вклад" || title == "Накопительный счёт"
                        productType = DepositProductType.DEPOSIT
                        if (wasDefault) title = "Вклад"
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("product_type_${DepositProductType.DEPOSIT.storageKey}")
                )
                ProductTypeOptionCard(
                    title = "Ежедн. %",
                    subtitle = "На остаток дня",
                    icon = Icons.Outlined.Percent,
                    selected = productType == DepositProductType.SAVINGS_DAILY,
                    onClick = {
                        val wasDefault = title.isBlank() || title == "Вклад" || title == "Накопительный счёт"
                        productType = DepositProductType.SAVINGS_DAILY
                        if (wasDefault) title = "Накопительный счёт"
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("product_type_${DepositProductType.SAVINGS_DAILY.storageKey}")
                )
                ProductTypeOptionCard(
                    title = "Мин. остаток",
                    subtitle = "За период",
                    icon = Icons.Outlined.Savings,
                    selected = productType == DepositProductType.SAVINGS_MIN_BALANCE,
                    onClick = {
                        val wasDefault = title.isBlank() || title == "Вклад" || title == "Накопительный счёт"
                        productType = DepositProductType.SAVINGS_MIN_BALANCE
                        if (wasDefault) title = "Накопительный счёт"
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("product_type_${DepositProductType.SAVINGS_MIN_BALANCE.storageKey}")
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = productType.subtitleRu,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            // 2. Bank selector
            Text(
                text = "Банк",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 8.dp)
            ) {
                items(bankList, key = { it.bankName }) { preset ->
                    val selected = selectedBank == preset.bankName
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedBank = preset.bankName }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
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

            if (selectedBank == "Другой банк") {
                OutlinedTextField(
                    value = customBank,
                    onValueChange = { customBank = it },
                    label = { Text("Название банка") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 3. Title only (NO owner column)
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(if (isSavings) "Название счёта" else "Название вклада") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("deposit_title_input")
            )

            // 4. Amount & Rate
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = principalText,
                    onValueChange = { principalText = it },
                    label = { Text(if (isSavings) "Текущий остаток, ₽" else "Сумма вклада, ₽") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("deposit_amount_input")
                )
                OutlinedTextField(
                    value = rateText,
                    onValueChange = { rateText = it },
                    label = { Text(if (isSavings) "Базовая ставка, %" else "Ставка, %") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag("deposit_rate_input")
                )
            }

            if (!isSavings) {
                // ================= FIXED-TERM DEPOSIT SECTION =================
                Text(
                    text = "Срок вклада",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Manual term input in days FIRST, synced bidirectionally with endDateText
                OutlinedTextField(
                    value = termDaysText,
                    onValueChange = { raw ->
                        val digits = raw.filter(Char::isDigit).take(4)
                        termDaysText = digits
                        val days = digits.toIntOrNull()
                        val base = parsedStart ?: today
                        if (days != null && days > 0) {
                            if (parsedStart == null) {
                                startDateText = base.formatNumeric()
                            }
                            endDateText = base.plusDays(days).formatNumeric()
                        }
                    },
                    label = { Text("Срок, дней") },
                    placeholder = { Text("Например: 91, 181, 365") },
                    singleLine = true,
                    isError = parsedTermDays == null || parsedTermDays <= 0,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("deposit_term_days_input")
                )

                // Presets ONLY up to 1 year (NO 2 years preset)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf(
                            1 to "1 мес",
                            3 to "3 мес",
                            6 to "6 мес",
                            9 to "9 мес",
                            12 to "1 год"
                        )
                    ) { (months, label) ->
                        val isMatch = parsedStart != null && parsedEnd == parsedStart.plusMonths(months)
                        FilterChip(
                            selected = isMatch,
                            onClick = {
                                val base = parsedStart ?: today
                                val targetEnd = base.plusMonths(months)
                                startDateText = base.formatNumeric()
                                endDateText = targetEnd.formatNumeric()
                                termDaysText = base.daysUntil(targetEnd).coerceAtLeast(1).toString()
                            },
                            label = { Text("Срок $label") }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = startDateText,
                        onValueChange = { raw ->
                            startDateText = raw
                            val newStart = CalendarDate.parseNumeric(raw)
                            val days = termDaysText.toIntOrNull()
                            if (newStart != null && days != null && days > 0) {
                                endDateText = newStart.plusDays(days).formatNumeric()
                            }
                        },
                        label = { Text("Дата открытия") },
                        placeholder = { Text("ДД.ММ.ГГГГ") },
                        singleLine = true,
                        isError = parsedStart == null,
                        trailingIcon = {
                            IconButton(
                                onClick = { showStartDatePicker = true },
                                modifier = Modifier.testTag("deposit_start_date_picker")
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = "Выбрать дату открытия")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endDateText,
                        onValueChange = { raw ->
                            endDateText = raw
                            val newEnd = CalendarDate.parseNumeric(raw)
                            if (parsedStart != null && newEnd != null && newEnd > parsedStart) {
                                termDaysText = parsedStart.daysUntil(newEnd).toString()
                            }
                        },
                        label = { Text("Дата окончания") },
                        placeholder = { Text("ДД.ММ.ГГГГ") },
                        singleLine = true,
                        isError = !depositDatesValid,
                        trailingIcon = {
                            IconButton(
                                onClick = { showEndDatePicker = true },
                                modifier = Modifier.testTag("deposit_end_date_picker")
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = "Выбрать дату окончания")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Payout mode
                Text(
                    text = "Начисление процентов",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DepositPayoutMode.entries, key = { it.storageKey }) { mode ->
                        FilterChip(
                            selected = payoutMode == mode,
                            onClick = { payoutMode = mode },
                            label = { Text(mode.titleRu) }
                        )
                    }
                }

                // Live yield preview for deposit
                if (previewDepositProfit != null && parsedPrincipal != null && parsedStart != null && parsedEnd != null) {
                    val days = parsedStart.daysUntil(parsedEnd)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Прогноз дохода за ${MoneyFormatter.formatDaysRu(days)}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    text = "Итого к возврату: ${MoneyFormatter.formatKopecks(parsedPrincipal + previewDepositProfit)}",
                                    style = MoneyTextStyles.caption,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "+${MoneyFormatter.formatKopecks(previewDepositProfit)}",
                                style = MoneyTextStyles.medium,
                                color = financeColors.income
                            )
                        }
                    }
                }
            } else {
                // ================= SAVINGS ACCOUNT SECTION =================
                OutlinedTextField(
                    value = startDateText,
                    onValueChange = { startDateText = it },
                    label = { Text("Дата открытия счёта") },
                    placeholder = { Text("ДД.ММ.ГГГГ") },
                    singleLine = true,
                    isError = parsedStart == null,
                    trailingIcon = {
                        IconButton(
                            onClick = { showStartDatePicker = true },
                            modifier = Modifier.testTag("deposit_start_date_picker")
                        ) {
                            Icon(Icons.Outlined.CalendarMonth, contentDescription = "Выбрать дату открытия")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Расчётный день выплаты процентов",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = payoutDayText == "31",
                            onClick = { payoutDayText = "31" },
                            label = { Text("Последний день мес.") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = payoutDayText == "1",
                            onClick = { payoutDayText = "1" },
                            label = { Text("1-е число") }
                        )
                    }
                    item {
                        val openDay = (parsedStart ?: today).day.toString()
                        FilterChip(
                            selected = payoutDayText == openDay && openDay != "1" && openDay != "31",
                            onClick = { payoutDayText = openDay },
                            label = { Text("День открытия ($openDay)") }
                        )
                    }
                }
                OutlinedTextField(
                    value = payoutDayText,
                    onValueChange = { raw -> payoutDayText = raw.filter(Char::isDigit).take(2) },
                    label = { Text("День выплаты (1–31, 31 = последний день месяца)") },
                    singleLine = true,
                    isError = parsedPayoutDay == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("savings_payout_day_input")
                )

                // Capitalization toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Капитализация процентов", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Проценты остаются на счёте и увеличивают остаток",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = capitalizationEnabled,
                        onCheckedChange = { capitalizationEnabled = it },
                        modifier = Modifier.testTag("savings_capitalization_switch")
                    )
                }

                // Welcome promo rate block
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Приветственная промо-ставка", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Повышенный % на первые 2–3 месяца",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = promoEnabled,
                                onCheckedChange = { promoEnabled = it },
                                modifier = Modifier.testTag("savings_promo_switch")
                            )
                        }

                        AnimatedVisibility(visible = promoEnabled) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedTextField(
                                        value = promoRateText,
                                        onValueChange = { promoRateText = it },
                                        label = { Text("Промо, %") },
                                        singleLine = true,
                                        isError = parsedPromoRateBps == null || parsedPromoRateBps <= 0,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier
                                            .weight(0.9f)
                                            .testTag("savings_promo_rate_input")
                                    )
                                    OutlinedTextField(
                                        value = promoEndDateText,
                                        onValueChange = { promoEndDateText = it },
                                        label = { Text("Действует до") },
                                        placeholder = { Text("ДД.ММ.ГГГГ") },
                                        singleLine = true,
                                        isError = parsedPromoEnd == null,
                                        trailingIcon = {
                                            IconButton(
                                                onClick = { showPromoEndDatePicker = true },
                                                modifier = Modifier.testTag("savings_promo_end_picker")
                                            ) {
                                                Icon(
                                                    Icons.Outlined.CalendarMonth,
                                                    contentDescription = "Выбрать дату окончания промо-ставки"
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1.3f)
                                            .testTag("savings_promo_end_input")
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            val base = parsedStart ?: today
                                            promoEndDateText = base.plusMonths(2).formatNumeric()
                                        },
                                        label = { Text("2 мес.") }
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            val base = parsedStart ?: today
                                            promoEndDateText = base.plusMonths(3).formatNumeric()
                                        },
                                        label = { Text("3 мес.") }
                                    )
                                }
                            }
                        }
                    }
                }

                // Live savings period yield preview
                previewSavingsCalc?.let { calc ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Выплата ${calc.nextPayoutDate?.formatShortRu() ?: ""}",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Text(
                                        text = buildString {
                                            append("Ставка: ${MoneyFormatter.formatRateBps(calc.effectiveRateBps)}")
                                            if (calc.isPromoActive) append(" (промо)")
                                        },
                                        style = MoneyTextStyles.caption,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "+${MoneyFormatter.formatKopecks(calc.projectedProfitKopecks)}",
                                    style = MoneyTextStyles.medium,
                                    color = financeColors.income
                                )
                            }
                            if (productType == DepositProductType.SAVINGS_MIN_BALANCE) {
                                Text(
                                    text = "Проценты начисляются на минимальный остаток за период — пополнения и снятия можно вести прямо в карточке счёта.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Optional planned end / max hold date for savings accounts
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Плановая дата снятия / закрытия (необязательно)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Учитывается в графике событий, напоминаниях и водопаде ликвидности.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = plannedEndDateText,
                            onValueChange = { plannedEndDateText = it },
                            label = { Text("Держать максимум до") },
                            placeholder = { Text("ДД.ММ.ГГГГ") },
                            singleLine = true,
                            isError = !plannedEndValid,
                            trailingIcon = {
                                Row {
                                    if (plannedEndDateText.isNotBlank()) {
                                        IconButton(
                                            onClick = { plannedEndDateText = "" },
                                            modifier = Modifier.testTag("savings_planned_end_clear")
                                        ) {
                                            Icon(
                                                Icons.Outlined.Close,
                                                contentDescription = "Очистить плановую дату"
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { showPlannedEndDatePicker = true },
                                        modifier = Modifier.testTag("savings_planned_end_picker")
                                    ) {
                                        Icon(
                                            Icons.Outlined.CalendarMonth,
                                            contentDescription = "Выбрать плановую дату закрытия"
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("savings_planned_end_input")
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(1 to "1 мес.", 2 to "2 мес.", 3 to "3 мес.", 6 to "6 мес.")) { (months, label) ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        val base = parsedStart ?: today
                                        plannedEndDateText = base.plusMonths(months).formatNumeric()
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }

                // Manual toggle to protect high-rate savings from spendable liquidity buffer
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp)
                        ) {
                            Text(
                                text = "Не учитывать в буфере ликвидности",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Например, социальный вклад или счёт под высокий % — не предлагать снимать на погашение кредиток.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = excludeFromLiquidityBuffer,
                            onCheckedChange = { excludeFromLiquidityBuffer = it },
                            modifier = Modifier.testTag("savings_exclude_buffer_switch")
                        )
                    }
                }
            }

            // Key Date Reminders
            Text(
                text = if (isSavings) "Напоминания о выплате и промо-ставке" else "Уведомления о дате окончания вклада",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = notify7Days,
                    onClick = { notify7Days = !notify7Days },
                    label = { Text("За 7 дн.") }
                )
                FilterChip(
                    selected = notify3Days,
                    onClick = { notify3Days = !notify3Days },
                    label = { Text("За 3 дн.") }
                )
                FilterChip(
                    selected = notify1Day,
                    onClick = { notify1Day = !notify1Day },
                    label = { Text("За 1 дн.") }
                )
                FilterChip(
                    selected = notifyOnDay,
                    onClick = { notifyOnDay = !notifyOnDay },
                    label = { Text("В день") }
                )
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(if (isSavings) "Заметка (условия, лимит на промо)" else "Заметка (автопролонгация, условия)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (existingDeposit != null && onDelete != null) {
                    OutlinedButton(
                        onClick = { onDelete(existingDeposit.id) },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "Удалить",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                Button(
                    onClick = {
                        if (canSave) {
                            val startEpoch = parsedStart!!.toEpochDay()
                            val finalEndEpoch = if (isSavings) {
                                parsedStart.plusMonths(1).toEpochDay()
                            } else {
                                parsedEnd!!.toEpochDay()
                            }
                            val effectivePayoutMode = if (isSavings) {
                                if (capitalizationEnabled) {
                                    DepositPayoutMode.MONTHLY_CAPITALIZATION.storageKey
                                } else {
                                    DepositPayoutMode.MONTHLY_PAYOUT.storageKey
                                }
                            } else {
                                payoutMode.storageKey
                            }
                            onSave(
                                DepositEntity(
                                    id = existingDeposit?.id ?: 0L,
                                    bankName = effectiveBank,
                                    title = title.trim(),
                                    ownerLabel = "",
                                    principalKopecks = parsedPrincipal!!,
                                    annualRateBps = parsedRateBps!!,
                                    startEpochDay = startEpoch,
                                    endEpochDay = finalEndEpoch,
                                    payoutMode = effectivePayoutMode,
                                    note = note.trim(),
                                    notify7Days = notify7Days,
                                    notify3Days = notify3Days,
                                    notify1Day = notify1Day,
                                    notifyOnDay = notifyOnDay,
                                    isClosed = existingDeposit?.isClosed ?: false,
                                    productType = productType.storageKey,
                                    payoutDay = if (isSavings) (parsedPayoutDay ?: 31) else 31,
                                    promoRateBps = if (isSavings && promoEnabled) parsedPromoRateBps else null,
                                    promoEndEpochDay = if (isSavings && promoEnabled) parsedPromoEnd?.toEpochDay() else null,
                                    capitalizationEnabled = if (isSavings) capitalizationEnabled else (payoutMode == DepositPayoutMode.MONTHLY_CAPITALIZATION),
                                    plannedEndEpochDay = if (isSavings) parsedPlannedEnd?.toEpochDay() else null,
                                    excludeFromLiquidityBuffer = if (isSavings) excludeFromLiquidityBuffer else false
                                )
                            )
                        }
                    },
                    enabled = canSave,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("deposit_save_btn")
                ) {
                    val saveLabel = when {
                        existingDeposit == null && isSavings -> "Сохранить счёт"
                        existingDeposit == null -> "Сохранить вклад"
                        isSavings -> "Обновить счёт"
                        else -> "Обновить вклад"
                    }
                    Text(saveLabel)
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }

    if (showStartDatePicker) {
        FinnaceDatePickerDialog(
            initialDate = parsedStart ?: today,
            onDismiss = { showStartDatePicker = false },
            onDateSelected = { picked ->
                startDateText = picked.formatNumeric()
                if (!isSavings) {
                    val days = termDaysText.toIntOrNull()?.takeIf { it > 0 }
                    if (days != null) {
                        endDateText = picked.plusDays(days).formatNumeric()
                    } else if (parsedEnd == null || parsedEnd <= picked) {
                        val nextEnd = picked.plusMonths(6)
                        endDateText = nextEnd.formatNumeric()
                        termDaysText = picked.daysUntil(nextEnd).toString()
                    }
                }
                showStartDatePicker = false
            }
        )
    }

    if (showEndDatePicker) {
        FinnaceDatePickerDialog(
            initialDate = parsedEnd ?: (parsedStart ?: today).plusMonths(6),
            onDismiss = { showEndDatePicker = false },
            onDateSelected = { picked ->
                endDateText = picked.formatNumeric()
                val base = parsedStart ?: today
                if (picked > base) {
                    termDaysText = base.daysUntil(picked).toString()
                }
                showEndDatePicker = false
            }
        )
    }

    if (showPromoEndDatePicker) {
        FinnaceDatePickerDialog(
            initialDate = parsedPromoEnd ?: (parsedStart ?: today).plusDays(60),
            onDismiss = { showPromoEndDatePicker = false },
            onDateSelected = { picked ->
                promoEndDateText = picked.formatNumeric()
                showPromoEndDatePicker = false
            }
        )
    }

    if (showPlannedEndDatePicker) {
        FinnaceDatePickerDialog(
            initialDate = parsedPlannedEnd ?: (parsedStart ?: today).plusMonths(2),
            onDismiss = { showPlannedEndDatePicker = false },
            onDateSelected = { picked ->
                plannedEndDateText = picked.formatNumeric()
                showPlannedEndDatePicker = false
            }
        )
    }
}

@Composable
private fun ProductTypeOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatBpsForInput(bps: Int): String {
    val whole = bps / 100
    val frac = bps % 100
    return if (frac == 0) {
        whole.toString()
    } else {
        "$whole,${frac.toString().padStart(2, '0').trimEnd('0')}"
    }
}
