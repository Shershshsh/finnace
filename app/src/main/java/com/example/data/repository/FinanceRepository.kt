package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.BuildConfig
import com.example.data.backup.BackupCodec
import com.example.data.backup.BackupSnapshot
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.AppDatabase
import com.example.data.local.AppPreferences
import com.example.data.local.CategoryEntity
import com.example.data.local.CreditCardEntity
import com.example.data.local.DepositEntity
import com.example.data.local.PreferencesStore
import com.example.data.local.SavingsMovementEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.BankPresets
import com.example.domain.CalendarDate
import com.example.domain.DepositCalculator
import com.example.domain.DepositProductType
import com.example.domain.GraceMode
import com.example.domain.GracePeriodCalculator
import com.example.notifications.KeyDateAlarmScheduler
import com.example.telemetry.AppTelemetry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

private data class CreditCardRollback(
    val cardAccountId: Long,
    val graceChanged: Boolean,
    val prevGraceStartEpochDay: Long?,
    val minPayChanged: Boolean,
    val prevMinPayEpochDay: Long?
)

class FinanceRepository(
    private val context: Context,
    private val database: AppDatabase,
    private val preferencesStore: PreferencesStore
) {
    private val accountDao = database.accountDao()
    private val categoryDao = database.categoryDao()
    private val transactionDao = database.transactionDao()
    private val creditCardDao = database.creditCardDao()
    private val depositDao = database.depositDao()
    private val savingsMovementDao = database.savingsMovementDao()

    val activeAccounts: Flow<List<AccountEntity>> = accountDao.observeActiveAccounts()
    val allAccounts: Flow<List<AccountEntity>> = accountDao.observeAllAccounts()
    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAllCategories()
    val transactions: Flow<List<TransactionEntity>> = transactionDao.observeAllTransactions()
    val creditCards: Flow<List<CreditCardEntity>> = creditCardDao.observeAllCards()
    val deposits: Flow<List<DepositEntity>> = depositDao.observeAllDeposits()
    val savingsMovements: Flow<List<SavingsMovementEntity>> = savingsMovementDao.observeAllMovements()
    val preferences: Flow<AppPreferences> = preferencesStore.preferencesFlow

    suspend fun ensureInitialized() {
        val existingCount = categoryDao.count()
        if (existingCount == 0) {
            val defaults = BankPresets.defaultCategories()
            categoryDao.insertAll(defaults)
            AppTelemetry.logEvent(
                name = "db_seeded_categories",
                params = mapOf("count" to defaults.size)
            )
        }
        syncWidgetAndAlarms()
    }

    suspend fun addAccount(
        name: String,
        bankName: String,
        type: String,
        initialBalanceKopecks: Long,
        colorHex: Long
    ): Long {
        val trimmedName = name.trim()
        val trimmedBank = bankName.trim()
        val id = accountDao.insert(
            AccountEntity(
                name = trimmedName,
                bankName = trimmedBank,
                type = type,
                balanceKopecks = initialBalanceKopecks,
                colorHex = colorHex
            )
        )
        AppTelemetry.logEvent(
            name = "account_created",
            params = mapOf(
                "account_id" to id,
                "name" to trimmedName,
                "bank" to trimmedBank,
                "type" to type,
                "balance_kopecks" to initialBalanceKopecks,
                "balance_rub" to AppTelemetry.formatRubles(initialBalanceKopecks)
            ),
            flushImmediately = true
        )
        syncWidgetAndAlarms()
        return id
    }

    suspend fun updateAccount(account: AccountEntity) {
        val before = accountDao.getById(account.id)
        accountDao.update(account)
        AppTelemetry.logEvent(
            name = "account_updated",
            params = mapOf(
                "account_id" to account.id,
                "name" to account.name,
                "bank" to account.bankName,
                "type" to account.type,
                "old_balance_rub" to before?.let { AppTelemetry.formatRubles(it.balanceKopecks) },
                "new_balance_rub" to AppTelemetry.formatRubles(account.balanceKopecks)
            ),
            flushImmediately = true
        )
        syncWidgetAndAlarms()
    }

    /**
     * Archives or restores an account.
     * Returns false if attempting to restore an orphaned CREDIT account whose card was deleted.
     */
    suspend fun archiveAccount(accountId: Long, archived: Boolean): Boolean {
        val acc = accountDao.getById(accountId) ?: return false
        if (!archived && acc.type == AccountType.CREDIT && creditCardDao.getByAccountId(accountId) == null) {
            AppTelemetry.logEvent(
                name = "account_restore_blocked_orphan",
                params = mapOf(
                    "account_id" to accountId,
                    "name" to acc.name,
                    "bank" to acc.bankName
                ),
                flushImmediately = true
            )
            return false
        }
        accountDao.setArchived(accountId, archived)
        AppTelemetry.logEvent(
            name = if (archived) "account_archived" else "account_restored",
            params = mapOf(
                "account_id" to accountId,
                "name" to acc.name,
                "bank" to acc.bankName,
                "type" to acc.type,
                "balance_rub" to AppTelemetry.formatRubles(acc.balanceKopecks)
            ),
            flushImmediately = true
        )
        syncWidgetAndAlarms()
        return true
    }

    suspend fun addCustomCategory(
        name: String,
        type: String,
        iconKey: String,
        colorHex: Long
    ): Long {
        val trimmed = name.trim()
        val id = categoryDao.insert(
            CategoryEntity(
                name = trimmed,
                type = type,
                iconKey = iconKey,
                colorHex = colorHex,
                isCustom = true
            )
        )
        AppTelemetry.logEvent(
            name = "category_created",
            params = mapOf(
                "category_id" to id,
                "name" to trimmed,
                "type" to type,
                "icon" to iconKey
            ),
            flushImmediately = true
        )
        return id
    }

    /**
     * Deletes a custom category and atomically clears dangling categoryId references
     * on transactions so analytics merges them cleanly under "Без категории".
     */
    suspend fun deleteCustomCategory(categoryId: Long): Int {
        var affectedTxCount = 0
        var deletedName = ""
        var deletedType = ""
        database.withTransaction {
            val existing = categoryDao.getById(categoryId)
            deletedName = existing?.name.orEmpty()
            deletedType = existing?.type.orEmpty()
            affectedTxCount = transactionDao.clearCategoryReference(categoryId)
            categoryDao.deleteCustomById(categoryId)
        }
        AppTelemetry.logEvent(
            name = "category_deleted",
            params = mapOf(
                "category_id" to categoryId,
                "name" to deletedName,
                "type" to deletedType,
                "affected_tx_count" to affectedTxCount
            ),
            flushImmediately = true
        )
        return affectedTxCount
    }

    /**
     * Atomically inserts a transaction, updates linked account balance(s) / credit card debt,
     * and stores exact credit-card rollback metadata so later Undo/Edit/Delete is 100% lossless.
     */
    suspend fun recordTransaction(
        type: String,
        amountKopecks: Long,
        accountId: Long,
        targetAccountId: Long?,
        categoryId: Long?,
        timestampMillis: Long,
        note: String
    ): Long {
        val effectiveTargetId = if (type == TransactionType.TRANSFER) targetAccountId else null
        val effectiveCategoryId = if (type == TransactionType.TRANSFER) null else categoryId
        val trimmedNote = note.trim()

        var rollbackSnapshot: CreditCardRollback? = null
        val insertedId = database.withTransaction {
            rollbackSnapshot = applyBalanceMutation(
                type = type,
                amountKopecks = amountKopecks,
                accountId = accountId,
                targetAccountId = effectiveTargetId,
                timestampMillis = timestampMillis,
                isReversal = false,
                rollback = null
            )
            transactionDao.insert(
                TransactionEntity(
                    type = type,
                    amountKopecks = amountKopecks,
                    accountId = accountId,
                    targetAccountId = effectiveTargetId,
                    categoryId = effectiveCategoryId,
                    timestampMillis = timestampMillis,
                    note = trimmedNote,
                    prevCardAccountId = rollbackSnapshot?.cardAccountId,
                    prevCardGraceChanged = rollbackSnapshot?.graceChanged == true,
                    prevCardGraceStartEpochDay = rollbackSnapshot?.prevGraceStartEpochDay,
                    prevCardMinPayChanged = rollbackSnapshot?.minPayChanged == true,
                    prevCardMinPayEpochDay = rollbackSnapshot?.prevMinPayEpochDay
                )
            )
        }

        val srcAcc = accountDao.getById(accountId)
        val dstAcc = effectiveTargetId?.let { accountDao.getById(it) }
        val cat = effectiveCategoryId?.let { categoryDao.getById(it) }
        AppTelemetry.logEvent(
            name = "tx_created",
            params = mapOf(
                "tx_id" to insertedId,
                "type" to type,
                "amount_kopecks" to amountKopecks,
                "amount_rub" to AppTelemetry.formatRubles(amountKopecks),
                "tx_date" to CalendarDate.fromEpochMillis(timestampMillis).formatNumeric(),
                "account_id" to accountId,
                "account_name" to srcAcc?.name,
                "account_bank" to srcAcc?.bankName,
                "account_balance_after_rub" to srcAcc?.let { AppTelemetry.formatRubles(it.balanceKopecks) },
                "target_account_id" to effectiveTargetId,
                "target_account_name" to dstAcc?.name,
                "target_account_bank" to dstAcc?.bankName,
                "target_balance_after_rub" to dstAcc?.let { AppTelemetry.formatRubles(it.balanceKopecks) },
                "category_id" to effectiveCategoryId,
                "category_name" to cat?.name,
                "note" to trimmedNote,
                "card_grace_changed" to (rollbackSnapshot?.graceChanged == true),
                "card_min_pay_auto_settled" to (rollbackSnapshot?.minPayChanged == true)
            ),
            flushImmediately = true
        )

        syncWidgetAndAlarms()
        return insertedId
    }

    /**
     * Atomically edits an existing transaction: reverses its prior balance/debt/card-anchor impact,
     * applies the new balance/debt/card-anchor impact, and updates the record in a single DB transaction.
     */
    suspend fun updateTransaction(
        transactionId: Long,
        type: String,
        amountKopecks: Long,
        accountId: Long,
        targetAccountId: Long?,
        categoryId: Long?,
        timestampMillis: Long,
        note: String
    ): Boolean {
        val effectiveTargetId = if (type == TransactionType.TRANSFER) targetAccountId else null
        val effectiveCategoryId = if (type == TransactionType.TRANSFER) null else categoryId
        val trimmedNote = note.trim()
        var oldEntity: TransactionEntity? = null

        val updated = database.withTransaction {
            val existing = transactionDao.getById(transactionId) ?: return@withTransaction false
            oldEntity = existing
            applyBalanceMutation(
                type = existing.type,
                amountKopecks = existing.amountKopecks,
                accountId = existing.accountId,
                targetAccountId = existing.targetAccountId,
                timestampMillis = existing.timestampMillis,
                isReversal = true,
                rollback = existing.toRollback()
            )
            val newRollback = applyBalanceMutation(
                type = type,
                amountKopecks = amountKopecks,
                accountId = accountId,
                targetAccountId = effectiveTargetId,
                timestampMillis = timestampMillis,
                isReversal = false,
                rollback = null
            )
            val newEntity = existing.copy(
                type = type,
                amountKopecks = amountKopecks,
                accountId = accountId,
                targetAccountId = effectiveTargetId,
                categoryId = effectiveCategoryId,
                timestampMillis = timestampMillis,
                note = trimmedNote,
                prevCardAccountId = newRollback?.cardAccountId,
                prevCardGraceChanged = newRollback?.graceChanged == true,
                prevCardGraceStartEpochDay = newRollback?.prevGraceStartEpochDay,
                prevCardMinPayChanged = newRollback?.minPayChanged == true,
                prevCardMinPayEpochDay = newRollback?.prevMinPayEpochDay
            )
            transactionDao.update(newEntity)
            true
        }
        if (updated) {
            val prev = oldEntity
            AppTelemetry.logEvent(
                name = "tx_updated",
                params = mapOf(
                    "tx_id" to transactionId,
                    "old_type" to prev?.type,
                    "new_type" to type,
                    "old_amount_rub" to prev?.let { AppTelemetry.formatRubles(it.amountKopecks) },
                    "new_amount_rub" to AppTelemetry.formatRubles(amountKopecks),
                    "old_date" to prev?.let { CalendarDate.fromEpochMillis(it.timestampMillis).formatNumeric() },
                    "new_date" to CalendarDate.fromEpochMillis(timestampMillis).formatNumeric(),
                    "old_account_id" to prev?.accountId,
                    "new_account_id" to accountId,
                    "old_target_account_id" to prev?.targetAccountId,
                    "new_target_account_id" to effectiveTargetId,
                    "old_category_id" to prev?.categoryId,
                    "new_category_id" to effectiveCategoryId,
                    "old_note" to prev?.note,
                    "new_note" to trimmedNote
                ),
                flushImmediately = true
            )
            syncWidgetAndAlarms()
        }
        return updated
    }

    suspend fun deleteTransaction(transactionId: Long, source: String = "dialog") {
        var deleted: TransactionEntity? = null
        database.withTransaction {
            val existing = transactionDao.getById(transactionId) ?: return@withTransaction
            deleted = existing
            transactionDao.deleteById(transactionId)
            applyBalanceMutation(
                type = existing.type,
                amountKopecks = existing.amountKopecks,
                accountId = existing.accountId,
                targetAccountId = existing.targetAccountId,
                timestampMillis = existing.timestampMillis,
                isReversal = true,
                rollback = existing.toRollback()
            )
        }
        deleted?.let { tx ->
            AppTelemetry.logEvent(
                name = "tx_deleted",
                params = mapOf(
                    "tx_id" to tx.id,
                    "source" to source,
                    "type" to tx.type,
                    "amount_rub" to AppTelemetry.formatRubles(tx.amountKopecks),
                    "tx_date" to CalendarDate.fromEpochMillis(tx.timestampMillis).formatNumeric(),
                    "account_id" to tx.accountId,
                    "target_account_id" to tx.targetAccountId,
                    "note" to tx.note,
                    "reverted_grace_start" to tx.prevCardGraceChanged,
                    "reverted_min_pay" to tx.prevCardMinPayChanged
                ),
                flushImmediately = true
            )
        }
        syncWidgetAndAlarms()
    }

    private fun TransactionEntity.toRollback(): CreditCardRollback? {
        val accId = prevCardAccountId ?: return null
        if (!prevCardGraceChanged && !prevCardMinPayChanged) return null
        return CreditCardRollback(
            cardAccountId = accId,
            graceChanged = prevCardGraceChanged,
            prevGraceStartEpochDay = prevCardGraceStartEpochDay,
            minPayChanged = prevCardMinPayChanged,
            prevMinPayEpochDay = prevCardMinPayEpochDay
        )
    }

    private suspend fun applyBalanceMutation(
        type: String,
        amountKopecks: Long,
        accountId: Long,
        targetAccountId: Long?,
        timestampMillis: Long,
        isReversal: Boolean,
        rollback: CreditCardRollback?
    ): CreditCardRollback? {
        val sign = if (isReversal) -1L else 1L
        var capturedRollback: CreditCardRollback? = null
        when (type) {
            TransactionType.EXPENSE -> {
                val source = accountDao.getById(accountId) ?: return null
                if (source.type == AccountType.CREDIT) {
                    capturedRollback = adjustCreditCardDebtByAccount(
                        accountId = accountId,
                        debtDeltaKopecks = amountKopecks * sign,
                        txMillis = timestampMillis,
                        isReversal = isReversal,
                        rollback = rollback
                    )
                } else {
                    accountDao.adjustBalance(accountId, -amountKopecks * sign)
                }
            }
            TransactionType.INCOME -> {
                val source = accountDao.getById(accountId) ?: return null
                if (source.type == AccountType.CREDIT) {
                    capturedRollback = adjustCreditCardDebtByAccount(
                        accountId = accountId,
                        debtDeltaKopecks = -amountKopecks * sign,
                        txMillis = timestampMillis,
                        isReversal = isReversal,
                        rollback = rollback
                    )
                } else {
                    accountDao.adjustBalance(accountId, amountKopecks * sign)
                }
            }
            TransactionType.TRANSFER -> {
                val source = accountDao.getById(accountId)
                val target = targetAccountId?.let { accountDao.getById(it) }
                if (source != null) {
                    if (source.type == AccountType.CREDIT) {
                        capturedRollback = adjustCreditCardDebtByAccount(
                            accountId = accountId,
                            debtDeltaKopecks = amountKopecks * sign,
                            txMillis = timestampMillis,
                            isReversal = isReversal,
                            rollback = rollback
                        )
                    } else {
                        accountDao.adjustBalance(accountId, -amountKopecks * sign)
                    }
                }
                if (target != null) {
                    if (target.type == AccountType.CREDIT) {
                        val targetRb = adjustCreditCardDebtByAccount(
                            accountId = target.id,
                            debtDeltaKopecks = -amountKopecks * sign,
                            txMillis = timestampMillis,
                            isReversal = isReversal,
                            rollback = rollback
                        )
                        if (targetRb != null) capturedRollback = targetRb
                    } else {
                        accountDao.adjustBalance(target.id, amountKopecks * sign)
                    }
                }
            }
        }
        return capturedRollback
    }

    private suspend fun adjustCreditCardDebtByAccount(
        accountId: Long,
        debtDeltaKopecks: Long,
        txMillis: Long,
        isReversal: Boolean,
        rollback: CreditCardRollback?
    ): CreditCardRollback? {
        val card = creditCardDao.getByAccountId(accountId) ?: return null
        val previousDebt = card.currentDebtKopecks
        val newDebt = (previousDebt + debtDeltaKopecks).coerceAtLeast(0L)
        val txDate = CalendarDate.fromEpochMillis(txMillis)
        val mode = GraceMode.fromKey(card.graceMode)

        val newGraceStart: Long?
        val newLastMinPay: Long?

        if (isReversal) {
            val matchesCard = rollback != null && rollback.cardAccountId == accountId
            newGraceStart = when {
                newDebt == 0L -> null
                matchesCard && rollback!!.graceChanged -> rollback.prevGraceStartEpochDay
                else -> card.graceStartEpochDay
            }
            newLastMinPay = when {
                newDebt == 0L -> null
                matchesCard && rollback!!.minPayChanged -> rollback.prevMinPayEpochDay
                else -> card.lastMinPaymentEpochDay
            }
            if (matchesCard && rollback!!.minPayChanged && newLastMinPay != card.lastMinPaymentEpochDay) {
                AppTelemetry.logEvent(
                    name = "card_min_payment_reverted_on_undo",
                    params = mapOf(
                        "card_id" to card.id,
                        "card_name" to card.cardName,
                        "bank" to card.bankName,
                        "restored_min_pay_epoch" to newLastMinPay,
                        "new_debt_rub" to AppTelemetry.formatRubles(newDebt)
                    )
                )
            }
        } else {
            // Forward mutation
            newGraceStart = when {
                newDebt == 0L -> null
                debtDeltaKopecks > 0L -> {
                    val candidateStart = when (mode) {
                        GraceMode.PURCHASE_BASED -> txDate.toEpochDay()
                        GraceMode.STATEMENT_BASED -> GracePeriodCalculator
                            .statementCycleStartFor(txDate, card.statementDay)
                            .toEpochDay()
                        GraceMode.CALENDAR_MONTH_END -> CalendarDate(txDate.year, txDate.month, 1).toEpochDay()
                    }
                    when {
                        card.graceStartEpochDay == null -> candidateStart
                        candidateStart < card.graceStartEpochDay -> candidateStart
                        else -> card.graceStartEpochDay
                    }
                }
                else -> card.graceStartEpochDay
            }

            // Auto-credit minimum payment when a non-reversal repayment covers >= minPaymentAmount
            newLastMinPay = when {
                newDebt == 0L -> null
                debtDeltaKopecks < 0L && previousDebt > 0L -> {
                    val repaidAmount = -debtDeltaKopecks
                    val requiredMin = GracePeriodCalculator.computeMinPaymentKopecks(
                        previousDebt,
                        card.minPaymentPercentBps
                    )
                    if (repaidAmount >= requiredMin) {
                        val statusBefore = GracePeriodCalculator.calculateCardStatus(card, txDate)
                        val nextMin = statusBefore.nextMinPaymentDate
                        if (nextMin != null) {
                            val settledAnchor = when (mode) {
                                GraceMode.STATEMENT_BASED -> {
                                    val stmtClose = nextMin.plusDays(-card.paymentPeriodDays.coerceIn(5, 60))
                                    maxOf(txDate, stmtClose).toEpochDay()
                                }
                                GraceMode.PURCHASE_BASED -> {
                                    val windowStart = nextMin.plusDays(-20)
                                    maxOf(txDate, windowStart).toEpochDay()
                                }
                                GraceMode.CALENDAR_MONTH_END -> {
                                    val monthStart = CalendarDate(nextMin.year, nextMin.month, 1)
                                    maxOf(txDate, monthStart).toEpochDay()
                                }
                            }
                            maxOf(card.lastMinPaymentEpochDay ?: Long.MIN_VALUE, settledAnchor)
                        } else {
                            card.lastMinPaymentEpochDay
                        }
                    } else {
                        card.lastMinPaymentEpochDay
                    }
                }
                else -> card.lastMinPaymentEpochDay
            }

            if (newDebt == 0L && previousDebt > 0L) {
                AppTelemetry.logEvent(
                    name = "card_debt_paid_off_reset",
                    params = mapOf(
                        "card_id" to card.id,
                        "card_name" to card.cardName,
                        "bank" to card.bankName,
                        "cleared_debt_rub" to AppTelemetry.formatRubles(previousDebt)
                    )
                )
            } else {
                if (newGraceStart != card.graceStartEpochDay && newGraceStart != null) {
                    AppTelemetry.logEvent(
                        name = "card_grace_started_or_shifted",
                        params = mapOf(
                            "card_id" to card.id,
                            "card_name" to card.cardName,
                            "bank" to card.bankName,
                            "mode" to mode.storageKey,
                            "old_grace_start" to card.graceStartEpochDay?.let { CalendarDate.fromEpochDay(it).formatNumeric() },
                            "new_grace_start" to CalendarDate.fromEpochDay(newGraceStart).formatNumeric()
                        )
                    )
                }
                if (newLastMinPay != card.lastMinPaymentEpochDay && newLastMinPay != null) {
                    AppTelemetry.logEvent(
                        name = "card_min_payment_auto_credited",
                        params = mapOf(
                            "card_id" to card.id,
                            "card_name" to card.cardName,
                            "bank" to card.bankName,
                            "repaid_rub" to AppTelemetry.formatRubles(-debtDeltaKopecks),
                            "settled_anchor" to CalendarDate.fromEpochDay(newLastMinPay).formatNumeric(),
                            "remaining_debt_rub" to AppTelemetry.formatRubles(newDebt)
                        )
                    )
                }
            }
        }

        val updatedCard = card.copy(
            currentDebtKopecks = newDebt,
            graceStartEpochDay = newGraceStart,
            lastMinPaymentEpochDay = newLastMinPay
        )
        creditCardDao.update(updatedCard)
        accountDao.setBalance(accountId, (updatedCard.creditLimitKopecks - newDebt).coerceAtLeast(0L))

        val graceChanged = newGraceStart != card.graceStartEpochDay
        val minPayChanged = newLastMinPay != card.lastMinPaymentEpochDay
        return if (!isReversal && (graceChanged || minPayChanged)) {
            CreditCardRollback(
                cardAccountId = accountId,
                graceChanged = graceChanged,
                prevGraceStartEpochDay = card.graceStartEpochDay,
                minPayChanged = minPayChanged,
                prevMinPayEpochDay = card.lastMinPaymentEpochDay
            )
        } else {
            null
        }
    }

    suspend fun saveCreditCard(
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
        colorHex: Long,
        today: CalendarDate = CalendarDate.today()
    ) {
        var savedCard: CreditCardEntity? = null
        database.withTransaction {
            val safeDebt = currentDebtKopecks.coerceAtLeast(0L)
            val safeLimit = creditLimitKopecks.coerceAtLeast(0L)
            val available = (safeLimit - safeDebt).coerceAtLeast(0L)
            val effectiveGraceStart: Long? = if (safeDebt <= 0L) {
                null
            } else {
                graceStartEpochDay ?: when (graceMode) {
                    GraceMode.STATEMENT_BASED -> GracePeriodCalculator
                        .statementCycleStartFor(today, statementDay)
                        .toEpochDay()
                    GraceMode.PURCHASE_BASED -> today.toEpochDay()
                    GraceMode.CALENDAR_MONTH_END -> CalendarDate(today.year, today.month, 1).toEpochDay()
                }
            }

            if (existingCardId == null) {
                val initialSettledMinPay = if (safeDebt > 0L) {
                    GracePeriodCalculator.computeInitialSettledMinPaymentEpochDay(
                        mode = graceMode,
                        graceDays = graceDays,
                        statementDay = statementDay,
                        paymentPeriodDays = paymentPeriodDays,
                        minPaymentDay = minPaymentDay,
                        graceStartEpochDay = effectiveGraceStart,
                        today = today
                    )
                } else {
                    null
                }

                val accountId = accountDao.insert(
                    AccountEntity(
                        name = cardName.trim(),
                        bankName = bankName.trim(),
                        type = AccountType.CREDIT,
                        balanceKopecks = available,
                        colorHex = colorHex
                    )
                )
                val entity = CreditCardEntity(
                    accountId = accountId,
                    bankName = bankName.trim(),
                    cardName = cardName.trim(),
                    creditLimitKopecks = safeLimit,
                    currentDebtKopecks = safeDebt,
                    graceMode = graceMode.storageKey,
                    graceDays = graceDays,
                    statementDay = statementDay,
                    paymentPeriodDays = paymentPeriodDays,
                    graceStartEpochDay = effectiveGraceStart,
                    minPaymentDay = minPaymentDay,
                    minPaymentPercentBps = minPaymentPercentBps,
                    remindersEnabled = remindersEnabled,
                    lastMinPaymentEpochDay = initialSettledMinPay,
                    colorHex = colorHex
                )
                val cardId = creditCardDao.insert(entity)
                savedCard = entity.copy(id = cardId)
            } else {
                val existing = creditCardDao.getById(existingCardId) ?: return@withTransaction
                val graceScheduleChanged = existing.graceStartEpochDay != effectiveGraceStart ||
                    existing.graceMode != graceMode.storageKey ||
                    existing.graceDays != graceDays ||
                    existing.statementDay != statementDay ||
                    existing.paymentPeriodDays != paymentPeriodDays ||
                    existing.minPaymentDay != minPaymentDay ||
                    (existing.currentDebtKopecks == 0L && safeDebt > 0L)

                val updatedLastMinPay = when {
                    safeDebt <= 0L -> null
                    graceScheduleChanged -> GracePeriodCalculator.computeInitialSettledMinPaymentEpochDay(
                        mode = graceMode,
                        graceDays = graceDays,
                        statementDay = statementDay,
                        paymentPeriodDays = paymentPeriodDays,
                        minPaymentDay = minPaymentDay,
                        graceStartEpochDay = effectiveGraceStart,
                        today = today
                    )
                    else -> existing.lastMinPaymentEpochDay
                }

                val updatedEntity = existing.copy(
                    bankName = bankName.trim(),
                    cardName = cardName.trim(),
                    creditLimitKopecks = safeLimit,
                    currentDebtKopecks = safeDebt,
                    graceMode = graceMode.storageKey,
                    graceDays = graceDays,
                    statementDay = statementDay,
                    paymentPeriodDays = paymentPeriodDays,
                    graceStartEpochDay = effectiveGraceStart,
                    minPaymentDay = minPaymentDay,
                    minPaymentPercentBps = minPaymentPercentBps,
                    remindersEnabled = remindersEnabled,
                    lastMinPaymentEpochDay = updatedLastMinPay,
                    colorHex = colorHex
                )
                creditCardDao.update(updatedEntity)
                savedCard = updatedEntity
                accountDao.getById(existing.accountId)?.let { acc ->
                    accountDao.update(
                        acc.copy(
                            name = cardName.trim(),
                            bankName = bankName.trim(),
                            balanceKopecks = available,
                            colorHex = colorHex
                        )
                    )
                }
            }
        }

        savedCard?.let { card ->
            val status = GracePeriodCalculator.calculateCardStatus(card, today)
            AppTelemetry.logEvent(
                name = "card_saved",
                params = mapOf(
                    "is_new" to (existingCardId == null),
                    "card_id" to card.id,
                    "bank" to card.bankName,
                    "card_name" to card.cardName,
                    "limit_rub" to AppTelemetry.formatRubles(card.creditLimitKopecks),
                    "debt_rub" to AppTelemetry.formatRubles(card.currentDebtKopecks),
                    "grace_mode" to card.graceMode,
                    "grace_days" to card.graceDays,
                    "statement_day" to card.statementDay,
                    "payment_period_days" to card.paymentPeriodDays,
                    "min_pay_day" to card.minPaymentDay,
                    "min_pay_bps" to card.minPaymentPercentBps,
                    "grace_start" to card.graceStartEpochDay?.let { CalendarDate.fromEpochDay(it).formatNumeric() },
                    "last_min_pay_anchor" to card.lastMinPaymentEpochDay?.let { CalendarDate.fromEpochDay(it).formatNumeric() },
                    "computed_grace_end" to status.graceEndDate?.formatNumeric(),
                    "computed_days_to_grace" to status.daysToGraceEnd,
                    "computed_next_min_pay" to status.nextMinPaymentDate?.formatNumeric(),
                    "computed_days_to_min_pay" to status.daysToMinPayment,
                    "computed_min_pay_rub" to AppTelemetry.formatRubles(status.minPaymentAmountKopecks),
                    "computed_urgency" to status.urgency.name,
                    "reminders_enabled" to card.remindersEnabled
                ),
                flushImmediately = true
            )
        }

        syncWidgetAndAlarms()
    }

    suspend fun markMinPaymentMade(cardId: Long, today: CalendarDate = CalendarDate.today()) {
        val card = creditCardDao.getById(cardId) ?: return
        val statusBefore = GracePeriodCalculator.calculateCardStatus(card, today)
        val nextMin = statusBefore.nextMinPaymentDate
        val mode = GraceMode.fromKey(card.graceMode)
        val settledEpoch = if (nextMin != null) {
            when (mode) {
                GraceMode.STATEMENT_BASED -> {
                    val stmtClose = nextMin.plusDays(-card.paymentPeriodDays.coerceIn(5, 60))
                    maxOf(today, stmtClose).toEpochDay()
                }
                GraceMode.PURCHASE_BASED -> {
                    val windowStart = nextMin.plusDays(-20)
                    maxOf(today, windowStart).toEpochDay()
                }
                GraceMode.CALENDAR_MONTH_END -> {
                    val monthStart = CalendarDate(nextMin.year, nextMin.month, 1)
                    maxOf(today, monthStart).toEpochDay()
                }
            }
        } else {
            today.toEpochDay()
        }
        val updated = card.copy(lastMinPaymentEpochDay = settledEpoch)
        creditCardDao.update(updated)
        val statusAfter = GracePeriodCalculator.calculateCardStatus(updated, today)
        AppTelemetry.logEvent(
            name = "card_min_payment_marked_manual",
            params = mapOf(
                "card_id" to card.id,
                "bank" to card.bankName,
                "card_name" to card.cardName,
                "prev_due_date" to nextMin?.formatNumeric(),
                "next_due_date" to statusAfter.nextMinPaymentDate?.formatNumeric(),
                "urgency_after" to statusAfter.urgency.name,
                "settled_epoch" to settledEpoch
            ),
            flushImmediately = true
        )
        syncWidgetAndAlarms()
    }

    suspend fun deleteCreditCard(cardId: Long) {
        var deletedCard: CreditCardEntity? = null
        database.withTransaction {
            val card = creditCardDao.getById(cardId) ?: return@withTransaction
            deletedCard = card
            creditCardDao.deleteById(cardId)
            accountDao.setArchived(card.accountId, true)
        }
        deletedCard?.let { card ->
            AppTelemetry.logEvent(
                name = "card_deleted",
                params = mapOf(
                    "card_id" to card.id,
                    "bank" to card.bankName,
                    "card_name" to card.cardName,
                    "debt_rub" to AppTelemetry.formatRubles(card.currentDebtKopecks)
                ),
                flushImmediately = true
            )
        }
        syncWidgetAndAlarms()
    }

    suspend fun saveDeposit(deposit: DepositEntity) {
        val sanitized = deposit.copy(ownerLabel = "")
        val isNew = sanitized.id == 0L
        val finalId = if (isNew) {
            depositDao.insert(sanitized)
        } else {
            depositDao.update(sanitized)
            sanitized.id
        }
        val saved = sanitized.copy(id = finalId)
        val movements = savingsMovementDao.getForDepositOnce(finalId)
        val calc = DepositCalculator.calculate(saved, movements = movements)
        AppTelemetry.logEvent(
            name = "deposit_saved",
            params = mapOf(
                "is_new" to isNew,
                "deposit_id" to finalId,
                "product_type" to saved.productType,
                "bank" to saved.bankName,
                "title" to saved.title,
                "principal_rub" to AppTelemetry.formatRubles(saved.principalKopecks),
                "rate_bps" to saved.annualRateBps,
                "promo_rate_bps" to saved.promoRateBps,
                "promo_end_date" to calc.promoEndDate?.formatNumeric(),
                "payout_day" to saved.payoutDay,
                "capitalization" to saved.capitalizationEnabled,
                "payout_mode" to saved.payoutMode,
                "start_date" to calc.startDate.formatNumeric(),
                "end_date" to calc.endDate.formatNumeric(),
                "total_days" to calc.totalDays,
                "days_remaining" to calc.daysRemaining,
                "projected_profit_rub" to AppTelemetry.formatRubles(calc.projectedProfitKopecks),
                "notify_7d" to saved.notify7Days,
                "notify_3d" to saved.notify3Days,
                "notify_1d" to saved.notify1Day,
                "notify_0d" to saved.notifyOnDay
            ),
            flushImmediately = true
        )
        syncWidgetAndAlarms()
    }

    suspend fun addSavingsMovement(
        depositId: Long,
        amountDeltaKopecks: Long,
        epochDay: Long,
        note: String = ""
    ): Boolean {
        if (amountDeltaKopecks == 0L) return false
        var updatedDeposit: DepositEntity? = null
        val applied = database.withTransaction {
            val deposit = depositDao.getById(depositId) ?: return@withTransaction false
            val nextBalance = deposit.principalKopecks + amountDeltaKopecks
            if (nextBalance < 0L) return@withTransaction false
            savingsMovementDao.insert(
                SavingsMovementEntity(
                    depositId = depositId,
                    amountDeltaKopecks = amountDeltaKopecks,
                    epochDay = epochDay,
                    note = note.trim()
                )
            )
            val updated = deposit.copy(principalKopecks = nextBalance)
            depositDao.update(updated)
            updatedDeposit = updated
            true
        }
        if (applied) {
            updatedDeposit?.let { dep ->
                AppTelemetry.logEvent(
                    name = "savings_movement_added",
                    params = mapOf(
                        "deposit_id" to dep.id,
                        "product_type" to dep.productType,
                        "bank" to dep.bankName,
                        "title" to dep.title,
                        "direction" to if (amountDeltaKopecks > 0L) "topup" else "withdraw",
                        "delta_rub" to AppTelemetry.formatRubles(kotlin.math.abs(amountDeltaKopecks)),
                        "new_balance_rub" to AppTelemetry.formatRubles(dep.principalKopecks),
                        "date" to CalendarDate.fromEpochDay(epochDay).formatNumeric()
                    ),
                    flushImmediately = true
                )
            }
            syncWidgetAndAlarms()
        }
        return applied
    }

    suspend fun deleteSavingsMovement(movementId: Long): Boolean {
        var affectedDeposit: DepositEntity? = null
        var deletedMovement: SavingsMovementEntity? = null
        val deleted = database.withTransaction {
            val movement = savingsMovementDao.getById(movementId) ?: return@withTransaction false
            val deposit = depositDao.getById(movement.depositId) ?: return@withTransaction false
            val rolledBackBalance = (deposit.principalKopecks - movement.amountDeltaKopecks).coerceAtLeast(0L)
            savingsMovementDao.deleteById(movementId)
            val updated = deposit.copy(principalKopecks = rolledBackBalance)
            depositDao.update(updated)
            affectedDeposit = updated
            deletedMovement = movement
            true
        }
        if (deleted) {
            AppTelemetry.logEvent(
                name = "savings_movement_deleted",
                params = mapOf(
                    "movement_id" to movementId,
                    "deposit_id" to affectedDeposit?.id,
                    "delta_rub" to deletedMovement?.let { AppTelemetry.formatRubles(kotlin.math.abs(it.amountDeltaKopecks)) },
                    "new_balance_rub" to affectedDeposit?.let { AppTelemetry.formatRubles(it.principalKopecks) }
                ),
                flushImmediately = true
            )
            syncWidgetAndAlarms()
        }
        return deleted
    }

    suspend fun toggleDepositClosed(depositId: Long, closed: Boolean) {
        val existing = depositDao.getById(depositId) ?: return
        depositDao.update(existing.copy(isClosed = closed))
        AppTelemetry.logEvent(
            name = "deposit_closed_toggled",
            params = mapOf(
                "deposit_id" to depositId,
                "product_type" to existing.productType,
                "bank" to existing.bankName,
                "title" to existing.title,
                "is_closed" to closed
            ),
            flushImmediately = true
        )
        syncWidgetAndAlarms()
    }

    suspend fun deleteDeposit(depositId: Long) {
        var existing: DepositEntity? = null
        database.withTransaction {
            existing = depositDao.getById(depositId)
            savingsMovementDao.deleteForDeposit(depositId)
            depositDao.deleteById(depositId)
        }
        AppTelemetry.logEvent(
            name = "deposit_deleted",
            params = mapOf(
                "deposit_id" to depositId,
                "product_type" to existing?.productType,
                "bank" to existing?.bankName,
                "title" to existing?.title
            ),
            flushImmediately = true
        )
        syncWidgetAndAlarms()
    }

    suspend fun setCreditRemindersEnabled(enabled: Boolean) {
        preferencesStore.setCreditRemindersEnabled(enabled)
        AppTelemetry.logEvent(
            name = "reminders_toggle_changed",
            params = mapOf("kind" to "credit", "enabled" to enabled),
            flushImmediately = true
        )
        syncWidgetAndAlarms()
    }

    suspend fun setDepositRemindersEnabled(enabled: Boolean) {
        preferencesStore.setDepositRemindersEnabled(enabled)
        AppTelemetry.logEvent(
            name = "reminders_toggle_changed",
            params = mapOf("kind" to "deposit", "enabled" to enabled),
            flushImmediately = true
        )
        syncWidgetAndAlarms()
    }

    suspend fun setGithubRepoOverride(repoSlug: String) {
        val normalized = PreferencesStore.normalizeGithubRepoSlug(repoSlug)
        preferencesStore.setGithubRepoOverride(normalized)
        AppTelemetry.logEvent(
            name = "github_repo_updated",
            params = mapOf("repo" to normalized),
            flushImmediately = true
        )
    }

    suspend fun exportBackupJson(): String {
        val snapshot = database.withTransaction {
            val prefs = preferencesStore.preferencesFlow.first()
            BackupSnapshot(
                schemaVersion = BackupCodec.CURRENT_SCHEMA_VERSION,
                exportedAtMillis = System.currentTimeMillis(),
                appVersionName = BuildConfig.VERSION_NAME,
                appVersionCode = BuildConfig.VERSION_CODE,
                accounts = accountDao.getAllAccountsOnce(),
                categories = categoryDao.getAllCategoriesOnce(),
                transactions = transactionDao.getAllTransactionsOnce(),
                creditCards = creditCardDao.getAllCardsOnce(),
                deposits = depositDao.getAllDepositsOnce(),
                savingsMovements = savingsMovementDao.getAllMovementsOnce(),
                creditRemindersEnabled = prefs.creditRemindersEnabled,
                depositRemindersEnabled = prefs.depositRemindersEnabled
            )
        }
        val json = BackupCodec.encode(snapshot)
        AppTelemetry.logEvent(
            name = "backup_exported",
            params = mapOf(
                "schema_version" to snapshot.schemaVersion,
                "accounts_count" to snapshot.accounts.size,
                "categories_count" to snapshot.categories.size,
                "transactions_count" to snapshot.transactions.size,
                "cards_count" to snapshot.creditCards.size,
                "deposits_count" to snapshot.deposits.size,
                "savings_movements_count" to snapshot.savingsMovements.size,
                "json_bytes" to json.toByteArray().size
            ),
            flushImmediately = true
        )
        return json
    }

    suspend fun restoreBackupSnapshot(snapshot: BackupSnapshot) {
        database.withTransaction {
            transactionDao.deleteAll()
            creditCardDao.deleteAll()
            savingsMovementDao.deleteAll()
            depositDao.deleteAll()
            accountDao.deleteAll()
            categoryDao.deleteAll()

            if (snapshot.categories.isNotEmpty()) {
                categoryDao.insertAll(snapshot.categories)
            } else {
                categoryDao.insertAll(BankPresets.defaultCategories())
            }
            if (snapshot.accounts.isNotEmpty()) {
                accountDao.insertAll(snapshot.accounts)
            }
            if (snapshot.creditCards.isNotEmpty()) {
                creditCardDao.insertAll(snapshot.creditCards)
            }
            if (snapshot.deposits.isNotEmpty()) {
                depositDao.insertAll(snapshot.deposits)
            }
            if (snapshot.savingsMovements.isNotEmpty()) {
                savingsMovementDao.insertAll(snapshot.savingsMovements)
            }
            if (snapshot.transactions.isNotEmpty()) {
                transactionDao.insertAll(snapshot.transactions)
            }
        }
        preferencesStore.restorePreferences(
            creditEnabled = snapshot.creditRemindersEnabled,
            depositEnabled = snapshot.depositRemindersEnabled
        )
        AppTelemetry.logEvent(
            name = "backup_restored",
            params = mapOf(
                "schema_version" to snapshot.schemaVersion,
                "source_app_version" to snapshot.appVersionName,
                "accounts_count" to snapshot.accounts.size,
                "categories_count" to snapshot.categories.size,
                "transactions_count" to snapshot.transactions.size,
                "cards_count" to snapshot.creditCards.size,
                "deposits_count" to snapshot.deposits.size,
                "savings_movements_count" to snapshot.savingsMovements.size
            ),
            flushImmediately = true
        )
        syncWidgetAndAlarms()
    }

    suspend fun syncWidgetAndAlarms() {
        runCatching {
            val cards = creditCardDao.getAllCardsOnce()
            val deposits = depositDao.getActiveDepositsOnce()
            val movementsByDepositId = savingsMovementDao.getAllMovementsOnce().groupBy { it.depositId }
            val prefs = preferencesStore.preferencesFlow.first()

            KeyDateAlarmScheduler.rescheduleAll(
                context = context,
                cards = cards,
                deposits = deposits,
                creditEnabled = prefs.creditRemindersEnabled,
                depositEnabled = prefs.depositRemindersEnabled,
                movementsByDepositId = movementsByDepositId
            )
        }.onFailure { err ->
            AppTelemetry.logError("alarm_sync", "Failed to reschedule key-date alarms", err)
        }
    }
}
