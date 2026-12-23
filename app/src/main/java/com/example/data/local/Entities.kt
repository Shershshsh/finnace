package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

object AccountType {
    const val DEBIT = "DEBIT"
    const val CASH = "CASH"
    const val SAVINGS = "SAVINGS"
    const val CREDIT = "CREDIT"

    fun labelRu(type: String): String = when (type) {
        DEBIT -> "Дебетовая"
        CASH -> "Наличные"
        SAVINGS -> "Накопительный"
        CREDIT -> "Кредитная"
        else -> "Счёт"
    }
}

object TransactionType {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
    const val TRANSFER = "TRANSFER"
}

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val bankName: String,
    val type: String = AccountType.DEBIT,
    val balanceKopecks: Long = 0L,
    val colorHex: Long = 0xFF059669L,
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String, // EXPENSE or INCOME
    val iconKey: String,
    val colorHex: Long,
    val isCustom: Boolean = false
)

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // EXPENSE, INCOME, TRANSFER
    val amountKopecks: Long,
    val accountId: Long,
    val targetAccountId: Long? = null,
    val categoryId: Long? = null,
    val timestampMillis: Long = System.currentTimeMillis(),
    val note: String = "",
    val prevCardAccountId: Long? = null,
    val prevCardGraceChanged: Boolean = false,
    val prevCardGraceStartEpochDay: Long? = null,
    val prevCardMinPayChanged: Boolean = false,
    val prevCardMinPayEpochDay: Long? = null
)

@Entity(tableName = "credit_cards")
data class CreditCardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val bankName: String,
    val cardName: String,
    val creditLimitKopecks: Long,
    val currentDebtKopecks: Long = 0L,
    val graceMode: String = "STATEMENT_BASED", // STATEMENT_BASED or PURCHASE_BASED
    val graceDays: Int = 55,
    val statementDay: Int = 1,
    val paymentPeriodDays: Int = 25,
    val graceStartEpochDay: Long? = null,
    val minPaymentDay: Int = 20,
    val minPaymentPercentBps: Int = 500, // 5.00%
    val remindersEnabled: Boolean = true,
    val lastMinPaymentEpochDay: Long? = null,
    val colorHex: Long = 0xFF334155L
)

@Entity(tableName = "deposits")
data class DepositEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bankName: String,
    val title: String,
    val ownerLabel: String = "",
    val principalKopecks: Long,
    val annualRateBps: Int, // e.g., 2100 = 21.00%
    val startEpochDay: Long,
    val endEpochDay: Long,
    val payoutMode: String = "END_OF_TERM",
    val note: String = "",
    val notify7Days: Boolean = true,
    val notify3Days: Boolean = true,
    val notify1Day: Boolean = true,
    val notifyOnDay: Boolean = true,
    val isClosed: Boolean = false,
    val productType: String = "DEPOSIT", // DEPOSIT, SAVINGS_DAILY, SAVINGS_MIN_BALANCE
    val payoutDay: Int = 1, // 1..31 (31 = последний день месяца)
    val promoRateBps: Int? = null,
    val promoEndEpochDay: Long? = null,
    val capitalizationEnabled: Boolean = true,
    val plannedEndEpochDay: Long? = null, // Optional max-hold / planned closure date for savings accounts
    val excludeFromLiquidityBuffer: Boolean = false // Manual flag to keep high-yield / strategic savings out of spendable buffer
)

@Entity(tableName = "savings_movements")
data class SavingsMovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val depositId: Long,
    val amountDeltaKopecks: Long, // >0 replenishment, <0 withdrawal
    val epochDay: Long,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
