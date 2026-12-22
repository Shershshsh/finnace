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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.domain.BankPresets
import com.example.domain.MoneyFormatter

@Composable
fun AccountEditorDialog(
    existingAccount: AccountEntity? = null,
    preselectedBank: String? = null,
    onSwitchToCreditCard: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        bankName: String,
        type: String,
        balanceKopecks: Long,
        colorHex: Long
    ) -> Unit
) {
    val initialBank = existingAccount?.bankName ?: preselectedBank ?: BankPresets.russianBanks.first().bankName
    val isInitialCustomBank = BankPresets.russianBanks.none { it.bankName == initialBank }
    var selectedBank by remember {
        mutableStateOf(if (isInitialCustomBank) "Другой банк" else initialBank)
    }
    var customBankName by remember {
        mutableStateOf(if (isInitialCustomBank) initialBank else "")
    }
    var accountName by remember {
        mutableStateOf(
            existingAccount?.name ?: if (initialBank == "Наличные") "Наличные" else "Основная карта"
        )
    }
    var accountType by remember {
        mutableStateOf(
            existingAccount?.type ?: if (initialBank == "Наличные") AccountType.CASH else AccountType.DEBIT
        )
    }
    var balanceText by remember {
        mutableStateOf(
            existingAccount?.let { MoneyFormatter.kopecksToEditableString(it.balanceKopecks) } ?: "0"
        )
    }

    val effectiveBank = if (selectedBank == "Другой банк") {
        customBankName.trim()
    } else {
        selectedBank
    }
    val parsedBalance = MoneyFormatter.parseRublesToKopecks(balanceText)
    val isValid = accountName.isNotBlank() && effectiveBank.isNotBlank() && parsedBalance != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existingAccount == null) "Новый счёт" else "Редактировать счёт",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (existingAccount == null && onSwitchToCreditCard != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilterChip(
                            selected = true,
                            onClick = {},
                            label = { Text("Дебетовый / свои") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = false,
                            onClick = onSwitchToCreditCard,
                            label = { Text("Кредитная карта") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("account_dialog_switch_credit")
                        )
                    }
                }
                Text(
                    text = "Выберите банк",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 4.dp)
                ) {
                    items(BankPresets.russianBanks, key = { it.bankName }) { preset ->
                        val isSelected = selectedBank == preset.bankName
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedBank = preset.bankName
                                    if (existingAccount == null) {
                                        accountName = if (preset.bankName == "Наличные") "Наличные" else preset.bankName
                                        accountType = if (preset.bankName == "Наличные") AccountType.CASH else AccountType.DEBIT
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(preset.colorHex))
                                )
                                Text(
                                    text = preset.bankName,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }

                if (selectedBank == "Другой банк") {
                    OutlinedTextField(
                        value = customBankName,
                        onValueChange = { customBankName = it },
                        label = { Text("Название банка") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = accountName,
                    onValueChange = { accountName = it },
                    label = { Text("Название счёта (напр. Black, Зарплатная)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("account_name_input")
                )

                if (existingAccount?.type != AccountType.CREDIT) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            AccountType.DEBIT to "Дебет",
                            AccountType.SAVINGS to "Накопит.",
                            AccountType.CASH to "Наличные"
                        ).forEach { (typeKey, label) ->
                            FilterChip(
                                selected = accountType == typeKey,
                                onClick = { accountType = typeKey },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text("Точный остаток, ₽ (можно с копейками)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("account_balance_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val balance = parsedBalance
                    if (isValid && balance != null) {
                        onSave(
                            accountName.trim(),
                            effectiveBank,
                            accountType,
                            balance,
                            BankPresets.colorForBank(effectiveBank)
                        )
                    }
                },
                enabled = isValid,
                modifier = Modifier.testTag("account_save_btn")
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}
