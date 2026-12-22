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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.DepositEntity
import com.example.domain.BankPresets
import com.example.domain.CalendarDate
import com.example.domain.DepositCalculator
import com.example.domain.DepositPayoutMode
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
    var title by remember { mutableStateOf(existingDeposit?.title ?: "Вклад") }
    var ownerLabel by remember { mutableStateOf(existingDeposit?.ownerLabel ?: "") }
    var principalText by remember {
        mutableStateOf(existingDeposit?.let { MoneyFormatter.kopecksToEditableString(it.principalKopecks) } ?: "")
    }
    var rateText by remember {
        mutableStateOf(
            existingDeposit?.let { (it.annualRateBps / 100.0).toString().removeSuffix(".0").replace('.', ',') } ?: "19"
        )
    }
    var startDateText by remember {
        mutableStateOf(
            existingDeposit?.let { CalendarDate.fromEpochDay(it.startEpochDay).formatNumeric() }
                ?: today.formatNumeric()
        )
    }
    var endDateText by remember {
        mutableStateOf(
            existingDeposit?.let { CalendarDate.fromEpochDay(it.endEpochDay).formatNumeric() }
                ?: today.plusMonths(6).formatNumeric()
        )
    }
    var payoutMode by remember {
        mutableStateOf(
            existingDeposit?.let { DepositPayoutMode.fromKey(it.payoutMode) } ?: DepositPayoutMode.END_OF_TERM
        )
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
    val datesValid = parsedStart != null && parsedEnd != null && parsedEnd > parsedStart

    val previewProfit = remember(parsedPrincipal, parsedRateBps, parsedStart, parsedEnd, payoutMode) {
        if (parsedPrincipal != null && parsedPrincipal > 0L && parsedRateBps != null && parsedStart != null && parsedEnd != null && parsedEnd > parsedStart) {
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

    val canSave = title.isNotBlank() &&
        effectiveBank.isNotBlank() &&
        parsedPrincipal != null && parsedPrincipal > 0L &&
        parsedRateBps != null && parsedRateBps >= 0 &&
        datesValid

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
                    text = if (existingDeposit == null) "Новый вклад" else "Редактировать вклад",
                    style = MaterialTheme.typography.headlineSmall
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Закрыть")
                }
            }

            // Bank selector
            Text(
                text = "Где открыт (банк)",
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
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedBank = preset.bankName }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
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

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Название вклада") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.2f)
                        .testTag("deposit_title_input")
                )
                OutlinedTextField(
                    value = ownerLabel,
                    onValueChange = { ownerLabel = it },
                    label = { Text("Кто / владелец") },
                    placeholder = { Text("Я, Семья...") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("deposit_owner_input")
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = principalText,
                    onValueChange = { principalText = it },
                    label = { Text("Сумма вклада, ₽") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("deposit_amount_input")
                )
                OutlinedTextField(
                    value = rateText,
                    onValueChange = { rateText = it },
                    label = { Text("Ставка, %") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag("deposit_rate_input")
                )
            }

            // Dates + quick term presets
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = startDateText,
                    onValueChange = { startDateText = it },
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
                    onValueChange = { endDateText = it },
                    label = { Text("Дата окончания") },
                    placeholder = { Text("ДД.ММ.ГГГГ") },
                    singleLine = true,
                    isError = !datesValid,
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

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf(3 to "3 мес", 6 to "6 мес", 9 to "9 мес", 12 to "1 год", 24 to "2 года")) { (months, label) ->
                    FilterChip(
                        selected = parsedStart != null && parsedEnd == parsedStart.plusMonths(months),
                        onClick = {
                            val base = parsedStart ?: today
                            startDateText = base.formatNumeric()
                            endDateText = base.plusMonths(months).formatNumeric()
                        },
                        label = { Text("Срок $label") }
                    )
                }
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

            // Live yield calculation preview
            if (previewProfit != null && parsedPrincipal != null) {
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
                        Column {
                            Text("Прогноз дохода за срок", style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = "Итого к возврату: ${MoneyFormatter.formatKopecks(parsedPrincipal + previewProfit)}",
                                style = MoneyTextStyles.caption,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "+${MoneyFormatter.formatKopecks(previewProfit)}",
                            style = MoneyTextStyles.medium,
                            color = financeColors.income
                        )
                    }
                }
            }

            // Key Date Reminders
            Text(
                text = "Уведомления о ключевых датах окончания",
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
                label = { Text("Заметка (автопролонгация, условия)") },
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
                            contentDescription = "Удалить вклад",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                Button(
                    onClick = {
                        if (canSave) {
                            onSave(
                                DepositEntity(
                                    id = existingDeposit?.id ?: 0L,
                                    bankName = effectiveBank,
                                    title = title.trim(),
                                    ownerLabel = ownerLabel.trim(),
                                    principalKopecks = parsedPrincipal!!,
                                    annualRateBps = parsedRateBps!!,
                                    startEpochDay = parsedStart!!.toEpochDay(),
                                    endEpochDay = parsedEnd!!.toEpochDay(),
                                    payoutMode = payoutMode.storageKey,
                                    note = note.trim(),
                                    notify7Days = notify7Days,
                                    notify3Days = notify3Days,
                                    notify1Day = notify1Day,
                                    notifyOnDay = notifyOnDay,
                                    isClosed = existingDeposit?.isClosed ?: false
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
                    Text(if (existingDeposit == null) "Сохранить вклад" else "Обновить вклад")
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
                if (parsedEnd == null || parsedEnd <= picked) {
                    endDateText = picked.plusMonths(6).formatNumeric()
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
                showEndDatePicker = false
            }
        )
    }
}
