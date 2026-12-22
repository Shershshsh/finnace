package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.CalendarDate
import com.example.domain.DepositCalculation
import com.example.domain.DepositCalculator
import com.example.domain.DepositProductType
import com.example.domain.MoneyFormatter
import com.example.ui.theme.LocalFinanceColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingsMovementDialog(
    calc: DepositCalculation,
    isWithdrawal: Boolean,
    today: CalendarDate,
    onDismiss: () -> Unit,
    onConfirm: (amountDeltaKopecks: Long, epochDay: Long, note: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val financeColors = LocalFinanceColors.current
    val deposit = calc.deposit
    var amountText by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf(today.formatNumeric()) }
    var note by remember { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }

    val parsedAmount = MoneyFormatter.parseRublesToKopecks(amountText)
    val parsedDate = CalendarDate.parseNumeric(dateText)
    val exceedsBalance = isWithdrawal && parsedAmount != null && parsedAmount > deposit.principalKopecks
    val canConfirm = parsedAmount != null &&
        parsedAmount > 0L &&
        !exceedsBalance &&
        parsedDate != null

    val withdrawalImpact = remember(calc, isWithdrawal, parsedAmount, parsedDate) {
        if (isWithdrawal &&
            calc.productType == DepositProductType.SAVINGS_MIN_BALANCE &&
            parsedAmount != null && parsedAmount > 0L &&
            !exceedsBalance &&
            parsedDate != null
        ) {
            DepositCalculator.estimateMinBalanceWithdrawalImpact(
                deposit = deposit,
                movements = calc.movements,
                withdrawalKopecks = parsedAmount,
                onDate = parsedDate,
                today = today
            )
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isWithdrawal) "Снять со счёта" else "Пополнить счёт",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "${deposit.bankName} • ${deposit.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Закрыть")
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Текущий остаток",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = MoneyFormatter.formatKopecks(deposit.principalKopecks),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }

            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text(if (isWithdrawal) "Сумма снятия, ₽" else "Сумма пополнения, ₽") },
                singleLine = true,
                isError = exceedsBalance,
                supportingText = if (exceedsBalance) {
                    { Text("Превышает текущий остаток на счёте") }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("savings_movement_amount_input")
            )

            if (isWithdrawal && deposit.principalKopecks > 0L) {
                FilterChip(
                    selected = parsedAmount == deposit.principalKopecks,
                    onClick = { amountText = MoneyFormatter.kopecksToEditableString(deposit.principalKopecks) },
                    label = { Text("Снять всё (${MoneyFormatter.formatKopecks(deposit.principalKopecks)})") }
                )
            }

            OutlinedTextField(
                value = dateText,
                onValueChange = { dateText = it },
                label = { Text("Дата операции") },
                placeholder = { Text("ДД.ММ.ГГГГ") },
                singleLine = true,
                isError = parsedDate == null,
                trailingIcon = {
                    IconButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.testTag("savings_movement_date_picker")
                    ) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = "Выбрать дату")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Комментарий (необязательно)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("savings_movement_note_input")
            )

            // Live interest-loss warning for minimum-balance withdrawals
            if (withdrawalImpact != null && withdrawalImpact.lostInterestKopecks > 0L) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = financeColors.warning.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, financeColors.warning.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("savings_min_balance_warning")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = financeColors.warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Потеря процентов: ~${MoneyFormatter.formatKopecks(withdrawalImpact.lostInterestKopecks)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = financeColors.warning
                            )
                            Text(
                                text = "Мин. остаток за период снизится с ${MoneyFormatter.formatKopecks(withdrawalImpact.oldMinBalanceKopecks)} до ${MoneyFormatter.formatKopecks(withdrawalImpact.newMinBalanceKopecks)}. Без потерь лучше снять ${withdrawalImpact.safeWithdrawalDate.formatShortRu()}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            } else if (!isWithdrawal && calc.productType == DepositProductType.SAVINGS_MIN_BALANCE) {
                val nextPeriodStart = calc.nextPayoutDate?.plusDays(1)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (nextPeriodStart != null) {
                            "Пополнение в середине периода начнёт приносить проценты с нового расчётного периода (${nextPeriodStart.formatShortRu()})."
                        } else {
                            "Пополнение увеличит базу начисления процентов со следующего расчётного периода."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Отмена")
                }
                Button(
                    onClick = {
                        val amount = parsedAmount ?: return@Button
                        val date = parsedDate ?: return@Button
                        val signedDelta = if (isWithdrawal) -amount else amount
                        onConfirm(signedDelta, date.toEpochDay(), note.trim())
                    },
                    enabled = canConfirm,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("savings_movement_confirm_btn")
                ) {
                    Text(if (isWithdrawal) "Снять" else "Пополнить")
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }

    if (showDatePicker) {
        FinnaceDatePickerDialog(
            initialDate = parsedDate ?: today,
            onDismiss = { showDatePicker = false },
            onDateSelected = { picked ->
                dateText = picked.formatNumeric()
                showDatePicker = false
            }
        )
    }
}
