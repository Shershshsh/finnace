package com.example

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CategoryEntity
import com.example.data.local.CreditCardEntity
import com.example.data.local.DepositEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.CalendarDate
import com.example.domain.CardCoverageStatus
import com.example.domain.CarouselAnalyticsCalculator
import com.example.domain.DepositProductType
import com.example.domain.GraceMode
import com.example.domain.UsageRanker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarouselAnalyticsAndUsageTest {

    @Test
    fun waterfall_partialCoverageDepositBeforeCardPayment_calculatesExactShortfall() {
        val today = CalendarDate(2026, 3, 1)
        // Deposit 50 000 ₽ at 0% (for exact principal check) maturing March 10
        val deposit = DepositEntity(
            id = 1L,
            bankName = "Т-Банк",
            title = "Вклад 50к",
            principalKopecks = 5_000_000L,
            annualRateBps = 0,
            startEpochDay = CalendarDate(2026, 2, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 3, 10).toEpochDay(),
            productType = DepositProductType.DEPOSIT.storageKey
        )
        // Daily-% savings account holding 30 000 ₽
        val dailySavings = DepositEntity(
            id = 2L,
            bankName = "Озон Банк",
            title = "Ежедневный %",
            principalKopecks = 3_000_000L,
            annualRateBps = 0,
            startEpochDay = CalendarDate(2026, 2, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 3, 31).toEpochDay(),
            productType = DepositProductType.SAVINGS_DAILY.storageKey,
            payoutDay = 31
        )
        // Credit card 100 000 ₽ due March 31 (CALENDAR_MONTH_END -> no intermediate min pay)
        val card = CreditCardEntity(
            id = 10L,
            accountId = 100L,
            bankName = "ВБ Банк",
            cardName = "WB Кэш",
            creditLimitKopecks = 15_000_000L,
            currentDebtKopecks = 10_000_000L,
            graceMode = GraceMode.CALENDAR_MONTH_END.storageKey,
            graceDays = 31,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = today.toEpochDay(),
            minPaymentDay = 31,
            minPaymentPercentBps = 300
        )

        val snap = CarouselAnalyticsCalculator.calculate(
            cards = listOf(card),
            deposits = listOf(deposit, dailySavings),
            today = today
        )

        // 50k matures Mar 10 -> pool +50k; -100k due Mar 31 -> pool -50k => need 50k on daily-%
        assertEquals(5_000_000L, snap.requiredDailyLiquidityKopecks)
        assertEquals(3_000_000L, snap.dailySavingsBalanceKopecks)
        // Have 30k, need 50k => deficit of 20k
        assertTrue(snap.hasDeficit)
        assertEquals(2_000_000L, snap.deficitAmountKopecks)
        assertEquals(CalendarDate(2026, 3, 31), snap.peakDeficitDate)
        assertEquals(CardCoverageStatus.NEEDS_TOPUP, snap.cardCoverage[10L])
    }

    @Test
    fun waterfall_paymentBeforeDepositMaturity_requiresFullPaymentAmountOnDaily() {
        val today = CalendarDate(2026, 3, 1)
        // Deposit 100 000 ₽ matures AFTER the card payment (April 15)
        val deposit = DepositEntity(
            id = 1L,
            bankName = "Сбер",
            title = "Вклад 100к",
            principalKopecks = 10_000_000L,
            annualRateBps = 1800,
            startEpochDay = CalendarDate(2026, 1, 15).toEpochDay(),
            endEpochDay = CalendarDate(2026, 4, 15).toEpochDay(),
            productType = DepositProductType.DEPOSIT.storageKey
        )
        val dailySavings = DepositEntity(
            id = 2L,
            bankName = "Альфа-Банк",
            title = "Ежедневный %",
            principalKopecks = 6_000_000L, // 60 000 ₽
            annualRateBps = 1600,
            startEpochDay = CalendarDate(2026, 2, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 3, 31).toEpochDay(),
            productType = DepositProductType.SAVINGS_DAILY.storageKey,
            payoutDay = 31
        )
        // Card debt 40 000 ₽ due March 31
        val card = CreditCardEntity(
            id = 11L,
            accountId = 101L,
            bankName = "ВБ Банк",
            cardName = "WB Кэш",
            creditLimitKopecks = 10_000_000L,
            currentDebtKopecks = 4_000_000L,
            graceMode = GraceMode.CALENDAR_MONTH_END.storageKey,
            graceDays = 31,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = today.toEpochDay(),
            minPaymentDay = 31,
            minPaymentPercentBps = 300
        )

        val snap = CarouselAnalyticsCalculator.calculate(
            cards = listOf(card),
            deposits = listOf(deposit, dailySavings),
            today = today
        )

        // Daily-% interest payout also arrives on March 31 (before outflows on same date)
        assertTrue(snap.requiredDailyLiquidityKopecks > 0L)
        assertTrue(snap.requiredDailyLiquidityKopecks <= 4_000_000L)
        assertFalse(snap.hasDeficit)
        assertEquals(CardCoverageStatus.COVERED_WITH_DAILY, snap.cardCoverage[11L])
        // Calendar month profit and average monthly profit are both positive
        assertTrue(snap.calendarMonthProfitKopecks > 0L)
        assertTrue(snap.averageMonthlyProfitKopecks > 0L)
        assertTrue(snap.weightedAverageRateBps in 1600..1800)
    }

    @Test
    fun waterfall_doesNotDoubleCountMinPaymentAndGraceEndDebt() {
        val today = CalendarDate(2026, 3, 1)
        // Statement-based card with 120-day grace starting March 1 -> min payments in April/May/June + grace end June 29
        val card = CreditCardEntity(
            id = 20L,
            accountId = 200L,
            bankName = "ОТП Банк",
            cardName = "120 дней",
            creditLimitKopecks = 20_000_000L,
            currentDebtKopecks = 10_000_000L, // 100 000 ₽
            graceMode = GraceMode.STATEMENT_BASED.storageKey,
            graceDays = 120,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = today.toEpochDay(),
            minPaymentDay = 21,
            minPaymentPercentBps = 300
        )

        val snap = CarouselAnalyticsCalculator.calculate(
            cards = listOf(card),
            deposits = emptyList(),
            today = today
        )

        // Sum of all outflows for this card must equal exactly 100 000 ₽ (never > 100 000 ₽!)
        val totalOutflows = snap.waterfallSteps.filter { it.deltaKopecks < 0L }.sumOf { -it.deltaKopecks }
        assertEquals(10_000_000L, totalOutflows)
        assertEquals(10_000_000L, snap.requiredDailyLiquidityKopecks)
    }

    @Test
    fun usageRanker_ordersAccountsAndCategoriesByRecentFrequency() {
        val today = CalendarDate(2026, 12, 22)
        val acc1 = AccountEntity(id = 1L, name = "Редкая Дебет", bankName = "Сбер", type = AccountType.DEBIT, balanceKopecks = 100_000L, colorHex = 0xFF16A34AL)
        val acc2 = AccountEntity(id = 2L, name = "Частая Дебет", bankName = "Т-Банк", type = AccountType.DEBIT, balanceKopecks = 200_000L, colorHex = 0xFFF59E0BL)
        val cc1 = AccountEntity(id = 3L, name = "Редкая Кредитка", bankName = "ВТБ", type = AccountType.CREDIT, balanceKopecks = 1_000_000L, colorHex = 0xFF2563EBL)
        val cc2 = AccountEntity(id = 4L, name = "Частая Кредитка", bankName = "Альфа", type = AccountType.CREDIT, balanceKopecks = 2_000_000L, colorHex = 0xFFEF4444L)

        val cat1 = CategoryEntity(id = 10L, name = "Редкая", type = TransactionType.EXPENSE, iconKey = "other", colorHex = 0xFF64748BL)
        val cat2 = CategoryEntity(id = 11L, name = "Частая", type = TransactionType.EXPENSE, iconKey = "groceries", colorHex = 0xFF10B981L)

        val recentTs = today.toLocalMillisAtHour(12)
        val txs = listOf(
            TransactionEntity(id = 1L, type = TransactionType.EXPENSE, amountKopecks = 50_000L, accountId = 2L, targetAccountId = null, categoryId = 11L, timestampMillis = recentTs),
            TransactionEntity(id = 2L, type = TransactionType.EXPENSE, amountKopecks = 60_000L, accountId = 2L, targetAccountId = null, categoryId = 11L, timestampMillis = recentTs),
            TransactionEntity(id = 3L, type = TransactionType.EXPENSE, amountKopecks = 70_000L, accountId = 4L, targetAccountId = null, categoryId = 11L, timestampMillis = recentTs)
        )

        val ranked = UsageRanker.rank(
            activeAccounts = listOf(acc1, acc2, cc1, cc2),
            categories = listOf(cat1, cat2),
            transactions = txs,
            today = today
        )

        assertEquals(listOf(2L, 1L), ranked.debitAccountsByUsage.map { it.id })
        assertEquals(listOf(4L, 3L), ranked.creditAccountsByUsage.map { it.id })
        assertEquals(listOf(11L, 10L), ranked.expenseCategoriesByUsage.map { it.id })
    }
}
