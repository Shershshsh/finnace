package com.example

import android.app.AlarmManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AccountType
import com.example.data.local.AppDatabase
import com.example.data.local.DepositEntity
import com.example.data.local.PreferencesStore
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.data.repository.FinanceRepository
import com.example.domain.CalendarDate
import com.example.domain.DepositPayoutMode
import com.example.domain.GraceMode
import com.example.domain.GracePeriodCalculator
import com.example.domain.GraceUrgency
import com.example.notifications.KeyDateAlarmScheduler
import com.example.telemetry.AppTelemetry
import com.example.telemetry.RecordingTelemetrySink
import com.example.ui.AnalyticsPeriod
import com.example.ui.BalanceViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FinanceRepositoryRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var prefs: PreferencesStore
    private lateinit var repo: FinanceRepository
    private lateinit var telemetrySink: RecordingTelemetrySink

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        telemetrySink = RecordingTelemetrySink()
        AppTelemetry.setSinkForTesting(telemetrySink)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = PreferencesStore(context)
        repo = FinanceRepository(context, db, prefs)
    }

    @After
    fun tearDown() {
        db.close()
        AppTelemetry.resetSink()
    }

    @Test
    fun newCreditCardWithDebt_neverStartsOverdue_andAutoCreditsMinPaymentOnRepayment() = runBlocking {
        val today = CalendarDate(2026, 12, 21)
        val debitId = repo.addAccount("Т-Банк Black", "Т-Банк", AccountType.DEBIT, 5_000_000L, 0xFFF59E0BL)

        // Add OTP 120 statement-based card with 20 000 ₽ debt today (Dec 21)
        repo.saveCreditCard(
            existingCardId = null,
            bankName = "ОТП Банк",
            cardName = "120 дней без %",
            creditLimitKopecks = 10_000_000L,
            currentDebtKopecks = 2_000_000L, // 20 000 ₽ (3% min pay = 600 ₽)
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 120,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = CalendarDate(2026, 12, 1).toEpochDay(),
            minPaymentDay = 20,
            minPaymentPercentBps = 300,
            remindersEnabled = true,
            colorHex = 0xFF16A34AL,
            today = today
        )

        val card = repo.creditCards.first().single()
        val initialStatus = GracePeriodCalculator.calculateCardStatus(card, today)
        assertEquals(GraceUrgency.SAFE, initialStatus.urgency)
        assertEquals(CalendarDate(2027, 1, 21), initialStatus.nextMinPaymentDate)
        assertEquals(60_000L, initialStatus.minPaymentAmountKopecks) // 600 ₽

        // 1. Small partial transfer (200 ₽ < 600 ₽) reduces debt but does NOT settle min payment
        repo.recordTransaction(
            type = TransactionType.TRANSFER,
            amountKopecks = 20_000L,
            accountId = debitId,
            targetAccountId = card.accountId,
            categoryId = null,
            timestampMillis = CalendarDate(2026, 12, 22).toLocalMillisAtHour(12),
            note = "Частично"
        )
        val afterSmall = repo.creditCards.first().single()
        assertEquals(1_980_000L, afterSmall.currentDebtKopecks)
        val statusAfterSmall = GracePeriodCalculator.calculateCardStatus(afterSmall, CalendarDate(2026, 12, 22))
        assertEquals(CalendarDate(2027, 1, 21), statusAfterSmall.nextMinPaymentDate)

        // 2. Transfer >= min payment (600 ₽) auto-settles Jan 21 min payment -> shifts to Feb 21!
        repo.recordTransaction(
            type = TransactionType.TRANSFER,
            amountKopecks = 60_000L,
            accountId = debitId,
            targetAccountId = card.accountId,
            categoryId = null,
            timestampMillis = CalendarDate(2026, 12, 23).toLocalMillisAtHour(12),
            note = "Мин. платёж"
        )
        val afterMinPay = repo.creditCards.first().single()
        assertEquals(1_920_000L, afterMinPay.currentDebtKopecks)
        assertNotNull(afterMinPay.lastMinPaymentEpochDay)
        val statusAfterMin = GracePeriodCalculator.calculateCardStatus(afterMinPay, CalendarDate(2026, 12, 23))
        assertEquals(CalendarDate(2027, 2, 21), statusAfterMin.nextMinPaymentDate)

        // 3. Full payoff resets debt, graceStartEpochDay, and lastMinPaymentEpochDay!
        repo.recordTransaction(
            type = TransactionType.TRANSFER,
            amountKopecks = 1_920_000L,
            accountId = debitId,
            targetAccountId = card.accountId,
            categoryId = null,
            timestampMillis = CalendarDate(2026, 12, 24).toLocalMillisAtHour(12),
            note = "Полное погашение"
        )
        val paidOff = repo.creditCards.first().single()
        assertEquals(0L, paidOff.currentDebtKopecks)
        assertNull(paidOff.graceStartEpochDay)
        assertNull(paidOff.lastMinPaymentEpochDay)
        assertEquals(10_000_000L, db.accountDao().getById(card.accountId)?.balanceKopecks)
        assertEquals(3_000_000L, db.accountDao().getById(debitId)?.balanceKopecks)
    }

    @Test
    fun creditCardMinPayment_revertsCleanlyOnUndoAndDownwardEdit() = runBlocking {
        val today = CalendarDate(2026, 12, 21)
        val debitId = repo.addAccount("Сбер", "Сбер", AccountType.DEBIT, 5_000_000L, 0xFF16A34AL)

        repo.saveCreditCard(
            existingCardId = null,
            bankName = "ОТП Банк",
            cardName = "120 дней",
            creditLimitKopecks = 10_000_000L,
            currentDebtKopecks = 2_000_000L,
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 120,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = CalendarDate(2026, 12, 1).toEpochDay(),
            minPaymentDay = 20,
            minPaymentPercentBps = 300,
            remindersEnabled = true,
            colorHex = 0xFF16A34AL,
            today = today
        )
        val initialCard = repo.creditCards.first().single()
        val initialMinPayEpoch = initialCard.lastMinPaymentEpochDay

        // Record transfer >= min payment (600 ₽)
        val repayTxId = repo.recordTransaction(
            type = TransactionType.TRANSFER,
            amountKopecks = 60_000L,
            accountId = debitId,
            targetAccountId = initialCard.accountId,
            categoryId = null,
            timestampMillis = CalendarDate(2026, 12, 23).toLocalMillisAtHour(12),
            note = "Платёж"
        )
        val afterRepay = repo.creditCards.first().single()
        assertEquals(CalendarDate(2027, 1, 1).toEpochDay(), afterRepay.lastMinPaymentEpochDay)
        assertEquals(
            CalendarDate(2027, 2, 21),
            GracePeriodCalculator.calculateCardStatus(afterRepay, today).nextMinPaymentDate
        )
        assertEquals(1_940_000L, afterRepay.currentDebtKopecks)

        // Undo via snackbar -> must restore exact prior lastMinPaymentEpochDay AND emit rollback event!
        repo.deleteTransaction(repayTxId, source = "snackbar_undo")
        val afterUndo = repo.creditCards.first().single()
        assertEquals(2_000_000L, afterUndo.currentDebtKopecks)
        assertEquals(initialMinPayEpoch, afterUndo.lastMinPaymentEpochDay)
        assertEquals(
            CalendarDate(2027, 1, 21),
            GracePeriodCalculator.calculateCardStatus(afterUndo, today).nextMinPaymentDate
        )
        assertTrue(
            "Expected card_min_payment_reverted_on_undo event",
            telemetrySink.events.any { it.name == "card_min_payment_reverted_on_undo" }
        )

        // Repay again, then edit downward from 600 ₽ to 200 ₽ (< min payment) -> must revert min pay!
        val repayTxId2 = repo.recordTransaction(
            type = TransactionType.TRANSFER,
            amountKopecks = 60_000L,
            accountId = debitId,
            targetAccountId = initialCard.accountId,
            categoryId = null,
            timestampMillis = CalendarDate(2026, 12, 23).toLocalMillisAtHour(12),
            note = "Ошибочная сумма"
        )
        assertEquals(CalendarDate(2027, 1, 1).toEpochDay(), repo.creditCards.first().single().lastMinPaymentEpochDay)

        val edited = repo.updateTransaction(
            transactionId = repayTxId2,
            type = TransactionType.TRANSFER,
            amountKopecks = 20_000L,
            accountId = debitId,
            targetAccountId = initialCard.accountId,
            categoryId = null,
            timestampMillis = CalendarDate(2026, 12, 23).toLocalMillisAtHour(12),
            note = "Исправлено до 200 ₽"
        )
        assertTrue(edited)
        val afterEditDown = repo.creditCards.first().single()
        assertEquals(1_980_000L, afterEditDown.currentDebtKopecks)
        assertEquals(initialMinPayEpoch, afterEditDown.lastMinPaymentEpochDay)
    }

    @Test
    fun earlierSpendDate_pullsGraceStartBack_andDeleteRestoresOriginalGraceStart() = runBlocking {
        val today = CalendarDate(2026, 12, 21)
        val dec15 = CalendarDate(2026, 12, 15)
        val dec5 = CalendarDate(2026, 12, 5)

        repo.saveCreditCard(
            existingCardId = null,
            bankName = "Альфа-Банк",
            cardName = "365 дней",
            creditLimitKopecks = 10_000_000L,
            currentDebtKopecks = 1_000_000L,
            graceMode = GraceMode.PURCHASE_BASED,
            graceDays = 365,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = dec15.toEpochDay(),
            minPaymentDay = 20,
            minPaymentPercentBps = 300,
            remindersEnabled = true,
            colorHex = 0xFFDC2626L,
            today = today
        )
        val card = repo.creditCards.first().single()
        assertEquals(dec15.toEpochDay(), card.graceStartEpochDay)

        // Back-dated spend on Dec 5 pulls graceStartEpochDay back to Dec 5
        val backdatedTxId = repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountKopecks = 250_000L,
            accountId = card.accountId,
            targetAccountId = null,
            categoryId = 1L,
            timestampMillis = dec5.toLocalMillisAtHour(12),
            note = "Забытая трата"
        )
        val afterBackdated = repo.creditCards.first().single()
        assertEquals(dec5.toEpochDay(), afterBackdated.graceStartEpochDay)
        assertEquals(1_250_000L, afterBackdated.currentDebtKopecks)

        // Deleting that back-dated spend restores graceStartEpochDay cleanly to Dec 15!
        repo.deleteTransaction(backdatedTxId, source = "dialog")
        val afterDelete = repo.creditCards.first().single()
        assertEquals(dec15.toEpochDay(), afterDelete.graceStartEpochDay)
        assertEquals(1_000_000L, afterDelete.currentDebtKopecks)
    }

    @Test
    fun atomicUpdateTransaction_reversesOldEffectAndAppliesNewAccountAmountTypeAndDate() = runBlocking {
        val accA = repo.addAccount("Сбер Дебет", "Сбер", AccountType.DEBIT, 1_000_000L, 0xFF16A34AL)
        val accB = repo.addAccount("ВТБ Дебет", "ВТБ", AccountType.DEBIT, 500_000L, 0xFF1D4ED8L)

        // Record expense of 2 000 ₽ on Acc A on Dec 21
        val txId = repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountKopecks = 200_000L,
            accountId = accA,
            targetAccountId = null,
            categoryId = 1L,
            timestampMillis = CalendarDate(2026, 12, 21).toLocalMillisAtHour(12),
            note = "Кофе"
        )
        assertEquals(800_000L, db.accountDao().getById(accA)?.balanceKopecks)

        // Edit: move to Acc B, change amount to 1 500 ₽, custom date Dec 10!
        val customDate = CalendarDate(2026, 12, 10)
        val updated = repo.updateTransaction(
            transactionId = txId,
            type = TransactionType.EXPENSE,
            amountKopecks = 150_000L,
            accountId = accB,
            targetAccountId = null,
            categoryId = 2L,
            timestampMillis = customDate.toLocalMillisAtHour(12),
            note = "Продукты"
        )
        assertTrue(updated)
        assertEquals(1_000_000L, db.accountDao().getById(accA)?.balanceKopecks) // Acc A restored!
        assertEquals(350_000L, db.accountDao().getById(accB)?.balanceKopecks)   // Acc B charged!
        val savedTx = db.transactionDao().getById(txId)!!
        assertEquals(customDate, CalendarDate.fromEpochMillis(savedTx.timestampMillis))
        assertEquals("Продукты", savedTx.note)

        // Verify tx_updated telemetry includes full before/after debug diff
        val updateEvent = telemetrySink.events.lastOrNull { it.name == "tx_updated" }
        assertNotNull(updateEvent)
        assertEquals(2000.0, updateEvent!!.params["old_amount_rub"])
        assertEquals(1500.0, updateEvent.params["new_amount_rub"])
        assertEquals(accA, updateEvent.params["old_account_id"])
        assertEquals(accB, updateEvent.params["new_account_id"])
        assertEquals("21.12.2026", updateEvent.params["old_date"])
        assertEquals("10.12.2026", updateEvent.params["new_date"])

        // Edit again: convert EXPENSE into TRANSFER 1 000 ₽ from Acc A -> Acc B
        repo.updateTransaction(
            transactionId = txId,
            type = TransactionType.TRANSFER,
            amountKopecks = 100_000L,
            accountId = accA,
            targetAccountId = accB,
            categoryId = null,
            timestampMillis = customDate.toLocalMillisAtHour(12),
            note = "Перекинул"
        )
        assertEquals(900_000L, db.accountDao().getById(accA)?.balanceKopecks) // 10 000 - 1 000
        assertEquals(600_000L, db.accountDao().getById(accB)?.balanceKopecks) // 5 000 + 1 000
    }

    @Test
    fun spendingOnZeroDebtStatementCard_pinsGraceStartAndDeleteResetsIt() = runBlocking {
        repo.saveCreditCard(
            existingCardId = null,
            bankName = "Т-Банк",
            cardName = "Платинум",
            creditLimitKopecks = 10_000_000L,
            currentDebtKopecks = 0L,
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 55,
            statementDay = 15,
            paymentPeriodDays = 25,
            graceStartEpochDay = null,
            minPaymentDay = 10,
            minPaymentPercentBps = 600,
            remindersEnabled = true,
            colorHex = 0xFFF59E0BL
        )
        val card = repo.creditCards.first().single()
        assertNull(card.graceStartEpochDay)

        val spendDate = CalendarDate(2026, 12, 21)
        val txId = repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountKopecks = 500_000L,
            accountId = card.accountId,
            targetAccountId = null,
            categoryId = 1L,
            timestampMillis = spendDate.toLocalMillisAtHour(12),
            note = "Покупка"
        )
        val afterSpend = repo.creditCards.first().single()
        assertEquals(500_000L, afterSpend.currentDebtKopecks)
        assertEquals(CalendarDate(2026, 12, 15).toEpochDay(), afterSpend.graceStartEpochDay)
        assertEquals(9_500_000L, db.accountDao().getById(card.accountId)?.balanceKopecks)

        repo.deleteTransaction(txId)
        val afterUndo = repo.creditCards.first().single()
        assertEquals(0L, afterUndo.currentDebtKopecks)
        assertNull(afterUndo.graceStartEpochDay)
        assertEquals(10_000_000L, db.accountDao().getById(card.accountId)?.balanceKopecks)
    }

    @Test
    fun deletedCreditCardAccount_cannotBeUnarchivedAsOrphan() = runBlocking {
        repo.saveCreditCard(
            existingCardId = null,
            bankName = "ВТБ",
            cardName = "Возможности",
            creditLimitKopecks = 5_000_000L,
            currentDebtKopecks = 0L,
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 110,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = null,
            minPaymentDay = 20,
            minPaymentPercentBps = 300,
            remindersEnabled = false,
            colorHex = 0xFF1D4ED8L
        )
        val card = repo.creditCards.first().single()
        repo.deleteCreditCard(card.id)

        // Attempting to unarchive orphaned CREDIT account must fail cleanly
        val restored = repo.archiveAccount(card.accountId, archived = false)
        assertFalse(restored)
        assertTrue(db.accountDao().getById(card.accountId)!!.isArchived)

        // Normal debit account archive & restore works fine
        val debitId = repo.addAccount("Озон", "Озон Банк", AccountType.DEBIT, 100_000L, 0xFF2563EBL)
        assertTrue(repo.archiveAccount(debitId, archived = true))
        assertTrue(db.accountDao().getById(debitId)!!.isArchived)
        assertTrue(repo.archiveAccount(debitId, archived = false))
        assertFalse(db.accountDao().getById(debitId)!!.isArchived)
    }

    @Test
    fun deleteCustomCategory_clearsTransactionReferences_andFutureOffsetUnlocks() = runBlocking {
        val accId = repo.addAccount("Т-Банк", "Т-Банк", AccountType.DEBIT, 500_000L, 0xFFF59E0BL)
        val catId = repo.addCustomCategory("Хобби", TransactionType.EXPENSE, "star", 0xFF8B5CF6L)

        val today = CalendarDate.today()
        val tx1 = repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountKopecks = 100_000L,
            accountId = accId,
            targetAccountId = null,
            categoryId = catId,
            timestampMillis = today.toLocalMillisAtHour(12),
            note = "Краски"
        )
        repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountKopecks = 50_000L,
            accountId = accId,
            targetAccountId = null,
            categoryId = null,
            timestampMillis = today.toLocalMillisAtHour(13),
            note = "Прочее"
        )

        // Delete custom category -> tx1.categoryId must become null atomically
        repo.deleteCustomCategory(catId)
        assertNull(db.transactionDao().getById(tx1)?.categoryId)
        assertNull(db.categoryDao().getById(catId))
        assertTrue(telemetrySink.events.any { it.name == "category_deleted" && it.params["name"] == "Хобби" })

        // Verify ViewModel maxAnalyticsOffset unlocks future offsets when future tx exists
        val vm = BalanceViewModel(repo)
        val futureDate = CalendarDate(2027, 2, 15)
        val baseDate = CalendarDate(2026, 12, 21)
        val futureTx = TransactionEntity(
            id = 99L,
            type = TransactionType.EXPENSE,
            amountKopecks = 10_000L,
            accountId = accId,
            targetAccountId = null,
            categoryId = null,
            timestampMillis = futureDate.toLocalMillisAtHour(12),
            note = "Будущий платёж"
        )
        assertEquals(2, vm.computeMaxAnalyticsOffset(AnalyticsPeriod.MONTH, listOf(futureTx), baseDate))
        assertEquals(1, vm.computeMaxAnalyticsOffset(AnalyticsPeriod.YEAR, listOf(futureTx), baseDate))
        assertTrue(vm.computeMaxAnalyticsOffset(AnalyticsPeriod.WEEK, listOf(futureTx), baseDate) >= 8)
        assertEquals(0, vm.computeMaxAnalyticsOffset(AnalyticsPeriod.MONTH, emptyList(), baseDate))
    }

    @Test
    fun migration1To2_preservesExistingTransactionsAndAddsRollbackColumns() {
        val dbName = "migration_test_v1_to_v2.db"
        context.deleteDatabase(dbName)

        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transactions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `type` TEXT NOT NULL,
                        `amountKopecks` INTEGER NOT NULL,
                        `accountId` INTEGER NOT NULL,
                        `targetAccountId` INTEGER,
                        `categoryId` INTEGER,
                        `timestampMillis` INTEGER NOT NULL,
                        `note` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `transactions` (`id`, `type`, `amountKopecks`, `accountId`, `targetAccountId`, `categoryId`, `timestampMillis`, `note`)
                    VALUES (42, 'EXPENSE', 150000, 1, NULL, 3, 1766318400000, 'Обед до миграции')
                    """.trimIndent()
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build()
        )
        try {
            val writable = helper.writableDatabase
            AppDatabase.MIGRATION_1_2.migrate(writable)

            val cursor = writable.query(
                "SELECT id, amountKopecks, note, prevCardAccountId, prevCardGraceChanged, prevCardGraceStartEpochDay, prevCardMinPayChanged, prevCardMinPayEpochDay FROM transactions WHERE id = 42"
            )
            cursor.use {
                assertTrue("Existing transaction row must survive migration", it.moveToFirst())
                assertEquals(42L, it.getLong(0))
                assertEquals(150000L, it.getLong(1))
                assertEquals("Обед до миграции", it.getString(2))
                assertTrue(it.isNull(3)) // prevCardAccountId
                assertEquals(0, it.getInt(4)) // prevCardGraceChanged
                assertTrue(it.isNull(5)) // prevCardGraceStartEpochDay
                assertEquals(0, it.getInt(6)) // prevCardMinPayChanged
                assertTrue(it.isNull(7)) // prevCardMinPayEpochDay
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun alarmScheduler_schedulesAndCancelsStaleAlarms_andLogsTelemetry() = runBlocking {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)

        val today = CalendarDate(2026, 12, 21)
        val nowMillis = today.toLocalMillisAtHour(8, 0)
        val deposit = DepositEntity(
            id = 7L,
            bankName = "Сбер",
            title = "Новогодний",
            principalKopecks = 10_000_000L,
            annualRateBps = 2000,
            startEpochDay = today.toEpochDay(),
            endEpochDay = today.plusDays(30).toEpochDay(),
            payoutMode = DepositPayoutMode.END_OF_TERM.storageKey,
            notify7Days = true,
            notify3Days = true,
            notify1Day = true,
            notifyOnDay = true,
            isClosed = false
        )

        KeyDateAlarmScheduler.rescheduleAll(
            context = context,
            cards = emptyList(),
            deposits = listOf(deposit),
            creditEnabled = true,
            depositEnabled = true,
            today = today,
            nowMillis = nowMillis
        )
        assertEquals(4, shadowAlarmManager.scheduledAlarms.size)
        val alarmEvent = telemetrySink.events.lastOrNull { it.name == "alarms_rescheduled" }
        assertNotNull(alarmEvent)
        assertEquals(4, alarmEvent!!.params["scheduled_deposit"])
        assertEquals(0, alarmEvent.params["scheduled_credit"])

        // Closing deposit or disabling reminders must actively cancel all 4 alarms!
        KeyDateAlarmScheduler.rescheduleAll(
            context = context,
            cards = emptyList(),
            deposits = listOf(deposit.copy(isClosed = true)),
            creditEnabled = true,
            depositEnabled = true,
            today = today,
            nowMillis = nowMillis
        )
        assertEquals(0, shadowAlarmManager.scheduledAlarms.size)
        val cancelEvent = telemetrySink.events.lastOrNull { it.name == "alarms_rescheduled" }
        assertEquals(0, cancelEvent!!.params["scheduled_deposit"])
        assertEquals(4, cancelEvent.params["cancelled_count"])
    }
}
