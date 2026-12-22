package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.CreditCardEntity
import com.example.domain.BankPresets
import com.example.domain.CalendarDate
import com.example.domain.CreditCardPreset
import com.example.domain.CreditCardPresets
import com.example.domain.GraceMode
import com.example.domain.GracePeriodCalculator
import com.example.domain.MoneyFormatter
import com.example.telemetry.AppTelemetry
import com.example.ui.theme.LocalFinanceColors

private enum class GraceAnchorInputMode {
    START_DATE,
    END_DATE
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreditCardEditorSheet(
    existingCard: CreditCardEntity?,
    onDismiss: () -> Unit,
    onDelete: ((Long) -> Unit)? = null,
    onSave: (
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
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val financeColors = LocalFinanceColors.current
    val bankList = remember { BankPresets.russianBanks.filter { it.bankName != "Наличные" } }
    val today = remember { CalendarDate.today() }

    val existingIsCustomBank = existingCard != null && bankList.none { it.bankName == existingCard.bankName }

    // Quiz step: 0 = Pick Bank, 1 = Pick Card Preset, 2 = Enter Limit/Debt + Optional Manual Tuning
    var step by remember { mutableIntStateOf(if (existingCard != null) 2 else 0) }
    var showAdvancedGrace by remember { mutableStateOf(existingCard != null) }

    var selectedBank by remember {
        mutableStateOf(
            when {
                existingCard == null -> bankList.first().bankName
                existingIsCustomBank -> "Другой банк"
                else -> existingCard.bankName
            }
        )
    }
    var customBank by remember {
        mutableStateOf(if (existingIsCustomBank) existingCard.bankName else "")
    }
    var selectedPresetTip by remember { mutableStateOf<String?>(null) }

    var cardName by remember { mutableStateOf(existingCard?.cardName ?: "Кредитная карта") }
    var limitText by remember {
        mutableStateOf(existingCard?.let { MoneyFormatter.kopecksToEditableString(it.creditLimitKopecks) } ?: "100000")
    }
    var debtText by remember {
        mutableStateOf(existingCard?.let { MoneyFormatter.kopecksToEditableString(it.currentDebtKopecks) } ?: "0")
    }
    var graceMode by remember {
        mutableStateOf(existingCard?.let { GraceMode.fromKey(it.graceMode) } ?: GraceMode.STATEMENT_BASED)
    }
    var graceDaysText by remember { mutableStateOf((existingCard?.graceDays ?: 120).toString()) }
    var statementDayText by remember { mutableStateOf((existingCard?.statementDay ?: 1).toString()) }
    var paymentWindowText by remember { mutableStateOf((existingCard?.paymentPeriodDays ?: 20).toString()) }

    val initialGraceStart = remember(existingCard) {
        existingCard?.graceStartEpochDay?.let { CalendarDate.fromEpochDay(it) } ?: today
    }
    var anchorInputMode by remember { mutableStateOf(GraceAnchorInputMode.START_DATE) }
    var graceStartText by remember { mutableStateOf(initialGraceStart.formatNumeric()) }
    var graceEndText by remember {
        mutableStateOf(initialGraceStart.plusDays(existingCard?.graceDays ?: 120).formatNumeric())
    }
    var showGraceDatePicker by remember { mutableStateOf(false) }

    var minPayDayText by remember { mutableStateOf((existingCard?.minPaymentDay ?: 20).toString()) }
    var minPayPercentText by remember {
        mutableStateOf(
            existingCard?.let { (it.minPaymentPercentBps / 100.0).toString().removeSuffix(".0") } ?: "3"
        )
    }
    var remindersEnabled by remember { mutableStateOf(existingCard?.remindersEnabled ?: true) }

    fun applyPreset(preset: CreditCardPreset) {
        selectedBank = preset.bankName
        cardName = preset.cardName
        graceMode = preset.graceMode
        graceDaysText = preset.graceDays.toString()
        statementDayText = preset.statementDay.toString()
        paymentWindowText = preset.paymentPeriodDays.toString()
        minPayDayText = preset.minPaymentDay.toString()
        minPayPercentText = (preset.minPaymentPercentBps / 100.0).toString().removeSuffix(".0")
        selectedPresetTip = preset.tipRu
        val defaultStart = when (preset.graceMode) {
            GraceMode.STATEMENT_BASED -> GracePeriodCalculator.statementCycleStartFor(today, preset.statementDay)
            GraceMode.PURCHASE_BASED -> today
            GraceMode.CALENDAR_MONTH_END -> CalendarDate(today.year, today.month, 1)
        }
        anchorInputMode = GraceAnchorInputMode.START_DATE
        graceStartText = defaultStart.formatNumeric()
        graceEndText = if (preset.graceMode == GraceMode.CALENDAR_MONTH_END) {
            GracePeriodCalculator.endOfCalendarMonth(defaultStart).formatNumeric()
        } else {
            defaultStart.plusDays(preset.graceDays).formatNumeric()
        }
        showAdvancedGrace = false
        step = 2
        AppTelemetry.logEvent(
            "card_quiz_preset_applied",
            mapOf(
                "bank" to preset.bankName,
                "preset_name" to preset.cardName,
                "mode" to preset.graceMode.storageKey,
                "grace_days" to preset.graceDays
            )
        )
    }

    val effectiveBank = if (selectedBank == "Другой банк") customBank.trim() else selectedBank
    val parsedLimit = MoneyFormatter.parseRublesToKopecks(limitText)
    val parsedDebt = MoneyFormatter.parseRublesToKopecks(debtText)
    val parsedGraceDays = if (graceMode == GraceMode.CALENDAR_MONTH_END) {
        31
    } else {
        graceDaysText.toIntOrNull()?.coerceIn(15, 365)
    }
    val parsedStatementDay = statementDayText.toIntOrNull()?.coerceIn(1, 31) ?: 1
    val parsedPaymentWindow = paymentWindowText.toIntOrNull()?.coerceIn(5, 60) ?: 20
    val parsedMinPayDay = minPayDayText.toIntOrNull()?.coerceIn(1, 31) ?: 20
    val parsedMinPayBps = MoneyFormatter.parseRateToBps(minPayPercentText) ?: 300

    val parsedGraceStart = CalendarDate.parseNumeric(graceStartText)
    val parsedGraceEnd = CalendarDate.parseNumeric(graceEndText)

    val resolvedGraceStartDate: CalendarDate? = when {
        graceMode == GraceMode.CALENDAR_MONTH_END -> {
            parsedGraceStart?.let { CalendarDate(it.year, it.month, 1) }
        }
        anchorInputMode == GraceAnchorInputMode.START_DATE -> parsedGraceStart
        else -> if (parsedGraceEnd != null && parsedGraceDays != null) {
            parsedGraceEnd.plusDays(-parsedGraceDays)
        } else {
            null
        }
    }

    val hasDebt = (parsedDebt ?: 0L) > 0L
    val debtExceedsLimit = parsedLimit != null && parsedDebt != null && parsedDebt > parsedLimit
    val dateInputValid = !hasDebt || resolvedGraceStartDate != null

    val canSave = cardName.isNotBlank() &&
        effectiveBank.isNotBlank() &&
        parsedLimit != null && parsedLimit > 0L &&
        parsedDebt != null && parsedDebt >= 0L &&
        parsedGraceDays != null &&
        dateInputValid

    // Keep paired start/end grace date text synchronized when graceDays or graceMode changes
    LaunchedEffect(parsedGraceDays, graceMode) {
        if (graceMode == GraceMode.CALENDAR_MONTH_END) {
            anchorInputMode = GraceAnchorInputMode.START_DATE
            val base = parsedGraceStart ?: CalendarDate(today.year, today.month, 1)
            graceEndText = GracePeriodCalculator.endOfCalendarMonth(base).formatNumeric()
            return@LaunchedEffect
        }
        val days = parsedGraceDays ?: return@LaunchedEffect
        when (anchorInputMode) {
            GraceAnchorInputMode.START_DATE -> parsedGraceStart?.let { s ->
                graceEndText = s.plusDays(days).formatNumeric()
            }
            GraceAnchorInputMode.END_DATE -> parsedGraceEnd?.let { e ->
                graceStartText = e.plusDays(-days).formatNumeric()
            }
        }
    }

    // Live calculation preview matching exact FinanceRepository.saveCreditCard logic
    val previewStatus = remember(
        hasDebt,
        parsedLimit,
        parsedDebt,
        graceMode,
        parsedGraceDays,
        parsedStatementDay,
        parsedPaymentWindow,
        parsedMinPayDay,
        parsedMinPayBps,
        resolvedGraceStartDate,
        existingCard
    ) {
        if (hasDebt && parsedLimit != null && parsedDebt != null && parsedGraceDays != null && resolvedGraceStartDate != null) {
            val graceEpoch = resolvedGraceStartDate.toEpochDay()
            val graceScheduleChanged = existingCard == null ||
                existingCard.graceStartEpochDay != graceEpoch ||
                existingCard.graceMode != graceMode.storageKey ||
                existingCard.graceDays != parsedGraceDays ||
                existingCard.statementDay != parsedStatementDay ||
                existingCard.paymentPeriodDays != parsedPaymentWindow ||
                existingCard.minPaymentDay != parsedMinPayDay ||
                existingCard.currentDebtKopecks == 0L

            val settledMin = if (graceScheduleChanged) {
                GracePeriodCalculator.computeInitialSettledMinPaymentEpochDay(
                    mode = graceMode,
                    graceDays = parsedGraceDays,
                    statementDay = parsedStatementDay,
                    paymentPeriodDays = parsedPaymentWindow,
                    minPaymentDay = parsedMinPayDay,
                    graceStartEpochDay = graceEpoch,
                    today = today
                )
            } else {
                existingCard.lastMinPaymentEpochDay
            }
            val previewEntity = CreditCardEntity(
                accountId = 0L,
                bankName = effectiveBank.ifBlank { "Банк" },
                cardName = cardName.ifBlank { "Карта" },
                creditLimitKopecks = parsedLimit,
                currentDebtKopecks = parsedDebt,
                graceMode = graceMode.storageKey,
                graceDays = parsedGraceDays,
                statementDay = parsedStatementDay,
                paymentPeriodDays = parsedPaymentWindow,
                graceStartEpochDay = graceEpoch,
                minPaymentDay = parsedMinPayDay,
                minPaymentPercentBps = parsedMinPayBps,
                lastMinPaymentEpochDay = settledMin
            )
            GracePeriodCalculator.calculateCardStatus(previewEntity, today)
        } else {
            null
        }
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
            // Top bar with Back arrow (on steps 1..2) + Title + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (existingCard == null && step > 0) {
                        IconButton(
                            onClick = { step -= 1 },
                            modifier = Modifier.testTag("credit_quiz_back")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Назад"
                            )
                        }
                    }
                    Column {
                        Text(
                            text = when {
                                existingCard != null -> "Условия кредитки"
                                step == 0 -> "Шаг 1 из 3 • Банк"
                                step == 1 -> "Шаг 2 из 3 • Карта"
                                else -> "Шаг 3 из 3 • Баланс и проверка"
                            },
                            style = MaterialTheme.typography.headlineSmall
                        )
                        if (existingCard == null) {
                            Text(
                                text = when (step) {
                                    0 -> "Выберите банк — мы подставим реальные условия"
                                    1 -> "Выберите тариф в $selectedBank или настройте свой"
                                    else -> "${effectiveBank.ifBlank { selectedBank }} • $cardName"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Закрыть")
                }
            }

            // Quiz progress bar for new cards
            if (existingCard == null) {
                LinearProgressIndicator(
                    progress = { (step + 1) / 3f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer,
                    strokeCap = StrokeCap.Round
                )
            }

            AnimatedContent(targetState = step, label = "credit_quiz_step") { currentStep ->
                when (currentStep) {
                    // ==================== STEP 0: BANK SELECTION ====================
                    0 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                bankList.forEach { preset ->
                                    val presetCount = CreditCardPresets.forBank(preset.bankName).size
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable {
                                                selectedBank = preset.bankName
                                                if (preset.bankName == "Другой банк") {
                                                    cardName = "Кредитная карта"
                                                    selectedPresetTip = null
                                                    showAdvancedGrace = true
                                                    step = 2
                                                } else {
                                                    step = 1
                                                }
                                            }
                                            .testTag("quiz_bank_${preset.shortCode}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(preset.colorHex))
                                            )
                                            Column {
                                                Text(
                                                    text = preset.bankName,
                                                    style = MaterialTheme.typography.titleSmall
                                                )
                                                if (presetCount > 0) {
                                                    Text(
                                                        text = if (presetCount == 1) "1 шаблон" else "$presetCount шаблона",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ==================== STEP 1: CARD PRESET SELECTION ====================
                    1 -> {
                        val bankPresets = remember(selectedBank) { CreditCardPresets.forBank(selectedBank) }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            bankPresets.forEach { cardPreset ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { applyPreset(cardPreset) }
                                        .testTag("quiz_preset_${cardPreset.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = cardPreset.cardName,
                                                style = MaterialTheme.typography.titleMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = cardPreset.badge,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = cardPreset.tipRu,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${cardPreset.graceMode.titleRu} • Мин. платёж ${MoneyFormatter.formatRateBps(cardPreset.minPaymentPercentBps)}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Icon(
                                                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }

                            // Custom manual option for this bank
                            OutlinedButton(
                                onClick = {
                                    cardName = "$selectedBank Кредитная"
                                    selectedPresetTip = null
                                    showAdvancedGrace = true
                                    step = 2
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("quiz_custom_card_btn")
                            ) {
                                Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Другой тариф — настроить вручную")
                            }
                        }
                    }

                    // ==================== STEP 2: LIMIT, DEBT & OPTIONAL FINE-TUNING ====================
                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (selectedBank == "Другой банк") {
                                OutlinedTextField(
                                    value = customBank,
                                    onValueChange = { customBank = it },
                                    label = { Text("Название банка") },
                                    singleLine = true,
                                    isError = customBank.isBlank(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            // Preset summary info box
                            if (selectedPresetTip != null) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            Icons.Outlined.Info,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                text = "${graceMode.titleRu} • ${graceDaysText} дн. • мин. платёж ${minPayPercentText}%",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                            Text(
                                                text = selectedPresetTip!!,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = cardName,
                                onValueChange = { cardName = it },
                                label = { Text("Название карты") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("credit_card_name_input")
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = limitText,
                                    onValueChange = { limitText = it },
                                    label = { Text("Кредитный лимит, ₽") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("credit_card_limit_input")
                                )
                                OutlinedTextField(
                                    value = debtText,
                                    onValueChange = { debtText = it },
                                    label = { Text("Текущий долг, ₽") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("credit_card_debt_input")
                                )
                            }

                            if (debtExceedsLimit) {
                                Text(
                                    text = "Текущий долг превышает указанный кредитный лимит",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = financeColors.warning
                                )
                            }

                            // When card carries debt > 0, ask grace start OR grace end date via calendar!
                            if (hasDebt) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Отсчёт текущего беспроцентного периода",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (graceMode != GraceMode.CALENDAR_MONTH_END) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            FilterChip(
                                                selected = anchorInputMode == GraceAnchorInputMode.START_DATE,
                                                onClick = {
                                                    anchorInputMode = GraceAnchorInputMode.START_DATE
                                                    val days = parsedGraceDays ?: 120
                                                    parsedGraceEnd?.let { end ->
                                                        graceStartText = end.plusDays(-days).formatNumeric()
                                                    }
                                                    AppTelemetry.logEvent("card_grace_anchor_changed", mapOf("mode" to "START_DATE"))
                                                },
                                                label = { Text("Старт грейса") },
                                                modifier = Modifier.testTag("grace_anchor_start")
                                            )
                                            FilterChip(
                                                selected = anchorInputMode == GraceAnchorInputMode.END_DATE,
                                                onClick = {
                                                    anchorInputMode = GraceAnchorInputMode.END_DATE
                                                    val days = parsedGraceDays ?: 120
                                                    parsedGraceStart?.let { start ->
                                                        graceEndText = start.plusDays(days).formatNumeric()
                                                    }
                                                    AppTelemetry.logEvent("card_grace_anchor_changed", mapOf("mode" to "END_DATE"))
                                                },
                                                label = { Text("Конец грейса (из банка)") },
                                                modifier = Modifier.testTag("grace_anchor_end")
                                            )
                                        }
                                    }

                                    val isStartMode = graceMode == GraceMode.CALENDAR_MONTH_END || anchorInputMode == GraceAnchorInputMode.START_DATE
                                    OutlinedTextField(
                                        value = if (isStartMode) graceStartText else graceEndText,
                                        onValueChange = { value ->
                                            if (graceMode == GraceMode.CALENDAR_MONTH_END) {
                                                graceStartText = value
                                                val parsed = CalendarDate.parseNumeric(value)
                                                if (parsed != null) {
                                                    graceEndText = GracePeriodCalculator.endOfCalendarMonth(parsed).formatNumeric()
                                                }
                                            } else if (isStartMode) {
                                                graceStartText = value
                                                val parsed = CalendarDate.parseNumeric(value)
                                                val days = parsedGraceDays ?: 120
                                                if (parsed != null) graceEndText = parsed.plusDays(days).formatNumeric()
                                            } else {
                                                graceEndText = value
                                                val parsed = CalendarDate.parseNumeric(value)
                                                val days = parsedGraceDays ?: 120
                                                if (parsed != null) graceStartText = parsed.plusDays(-days).formatNumeric()
                                            }
                                        },
                                        label = {
                                            Text(
                                                when {
                                                    graceMode == GraceMode.CALENDAR_MONTH_END -> "Месяц покупок / расхода"
                                                    isStartMode && graceMode == GraceMode.STATEMENT_BASED -> "Начало расчётного цикла"
                                                    isStartMode -> "Дата первой покупки"
                                                    else -> "Последний день без процентов"
                                                }
                                            )
                                        },
                                        placeholder = { Text("ДД.ММ.ГГГГ") },
                                        singleLine = true,
                                        isError = !dateInputValid,
                                        trailingIcon = {
                                            IconButton(
                                                onClick = { showGraceDatePicker = true },
                                                modifier = Modifier.testTag("credit_grace_date_picker_btn")
                                            ) {
                                                Icon(
                                                    Icons.Outlined.CalendarMonth,
                                                    contentDescription = "Выбрать дату в календаре"
                                                )
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    // Live schedule preview card
                                    previewStatus?.let { preview ->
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
                                                preview.graceEndDate?.let { gEnd ->
                                                    Text(
                                                        text = "Конец грейса: ${gEnd.formatFullRu()} (${
                                                            preview.daysToGraceEnd?.let { d ->
                                                                if (d < 0) "просрочено" else "через ${MoneyFormatter.formatDaysRu(d)}"
                                                            }.orEmpty()
                                                        })",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                                val minPayLine = preview.nextMinPaymentDate?.let { minDate ->
                                                    "Ближайший мин. платёж: ${minDate.formatFullRu()} • ${MoneyFormatter.formatKopecks(preview.minPaymentAmountKopecks)}"
                                                } ?: "Отдельного мин. платежа до конца грейса нет"
                                                Text(
                                                    text = minPayLine,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Collapsible manual override section
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showAdvancedGrace = !showAdvancedGrace }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.Tune,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "Скорректировать грейс вручную",
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                        }
                                        Icon(
                                            imageVector = if (showAdvancedGrace) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    AnimatedVisibility(visible = showAdvancedGrace) {
                                        Column(
                                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                            // Grace Mode choice
                                            GraceMode.entries.forEach { mode ->
                                                val isSelected = graceMode == mode
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                                    else MaterialTheme.colorScheme.surface,
                                                    border = BorderStroke(
                                                        width = if (isSelected) 1.5.dp else 1.dp,
                                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                                    ),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable { graceMode = mode }
                                                        .testTag("grace_mode_${mode.storageKey}")
                                                ) {
                                                    Column(modifier = Modifier.padding(10.dp)) {
                                                        Text(
                                                            text = mode.titleRu,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                                            else MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Text(
                                                            text = mode.subtitleRu,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }

                                            if (graceMode == GraceMode.CALENDAR_MONTH_END) {
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = MaterialTheme.colorScheme.surface,
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text(
                                                        text = "Беспроцентный период автоматически закрывается в последний день календарного месяца (28–31 числа). Если погасить долг полностью до конца месяца — 0%.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(10.dp)
                                                    )
                                                }
                                                OutlinedTextField(
                                                    value = minPayPercentText,
                                                    onValueChange = { minPayPercentText = it },
                                                    label = { Text("Обязательный платёж, %") },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            } else {
                                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    items(listOf(55, 60, 110, 115, 120, 140, 180, 365)) { presetDays ->
                                                        FilterChip(
                                                            selected = graceDaysText == presetDays.toString(),
                                                            onClick = {
                                                                graceDaysText = presetDays.toString()
                                                                parsedGraceStart?.let { start ->
                                                                    graceEndText = start.plusDays(presetDays).formatNumeric()
                                                                }
                                                            },
                                                            label = { Text("$presetDays дн.") }
                                                        )
                                                    }
                                                }

                                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                                    OutlinedTextField(
                                                        value = graceDaysText,
                                                        onValueChange = { raw ->
                                                            val digits = raw.filter(Char::isDigit)
                                                            graceDaysText = digits
                                                            val d = digits.toIntOrNull()?.coerceIn(15, 365)
                                                            if (d != null && parsedGraceStart != null && anchorInputMode == GraceAnchorInputMode.START_DATE) {
                                                                graceEndText = parsedGraceStart.plusDays(d).formatNumeric()
                                                            }
                                                        },
                                                        label = { Text("Грейс, дней") },
                                                        singleLine = true,
                                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    OutlinedTextField(
                                                        value = minPayPercentText,
                                                        onValueChange = { minPayPercentText = it },
                                                        label = { Text("Мин. платёж, %") },
                                                        singleLine = true,
                                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }

                                                if (graceMode == GraceMode.STATEMENT_BASED) {
                                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                                        OutlinedTextField(
                                                            value = statementDayText,
                                                            onValueChange = { statementDayText = it.filter(Char::isDigit) },
                                                            label = { Text("День выписки") },
                                                            singleLine = true,
                                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        OutlinedTextField(
                                                            value = paymentWindowText,
                                                            onValueChange = { paymentWindowText = it.filter(Char::isDigit) },
                                                            label = { Text("Дней на оплату") },
                                                            singleLine = true,
                                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                } else {
                                                    OutlinedTextField(
                                                        value = minPayDayText,
                                                        onValueChange = { minPayDayText = it.filter(Char::isDigit) },
                                                        label = { Text("День ежемесячного мин. платежа (1–31)") },
                                                        singleLine = true,
                                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Уведомления о платежах", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "За 3 дня, за 1 день и в день конца грейса",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(checked = remindersEnabled, onCheckedChange = { remindersEnabled = it })
                            }

                            if (existingCard != null) {
                                TextButton(onClick = { step = 1 }) {
                                    Text("Применить готовый шаблон банка")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (existingCard != null && onDelete != null) {
                                    OutlinedButton(
                                        onClick = { onDelete(existingCard.id) },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = "Удалить карту",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                                Button(
                                    onClick = {
                                        val limit = parsedLimit
                                        val debt = parsedDebt
                                        val graceDays = parsedGraceDays
                                        if (canSave && limit != null && debt != null && graceDays != null) {
                                            onSave(
                                                existingCard?.id,
                                                effectiveBank,
                                                cardName.trim(),
                                                limit,
                                                debt,
                                                graceMode,
                                                graceDays,
                                                parsedStatementDay,
                                                parsedPaymentWindow,
                                                if (hasDebt) resolvedGraceStartDate?.toEpochDay() else null,
                                                parsedMinPayDay,
                                                parsedMinPayBps,
                                                remindersEnabled,
                                                BankPresets.colorForBank(effectiveBank)
                                            )
                                        }
                                    },
                                    enabled = canSave,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("credit_card_save_btn")
                                ) {
                                    Text(if (existingCard == null) "Добавить в карусель" else "Сохранить условия")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
        }
    }

    if (showGraceDatePicker) {
        val isStartMode = graceMode == GraceMode.CALENDAR_MONTH_END || anchorInputMode == GraceAnchorInputMode.START_DATE
        val currentPickerDate = if (isStartMode) {
            parsedGraceStart ?: today
        } else {
            parsedGraceEnd ?: today.plusDays(parsedGraceDays ?: 120)
        }
        FinnaceDatePickerDialog(
            initialDate = currentPickerDate,
            onDismiss = { showGraceDatePicker = false },
            onDateSelected = { picked ->
                if (graceMode == GraceMode.CALENDAR_MONTH_END) {
                    val monthStart = CalendarDate(picked.year, picked.month, 1)
                    graceStartText = monthStart.formatNumeric()
                    graceEndText = GracePeriodCalculator.endOfCalendarMonth(monthStart).formatNumeric()
                } else {
                    val days = parsedGraceDays ?: 120
                    if (isStartMode) {
                        graceStartText = picked.formatNumeric()
                        graceEndText = picked.plusDays(days).formatNumeric()
                    } else {
                        graceEndText = picked.formatNumeric()
                        graceStartText = picked.plusDays(-days).formatNumeric()
                    }
                }
                showGraceDatePicker = false
            }
        )
    }
}
