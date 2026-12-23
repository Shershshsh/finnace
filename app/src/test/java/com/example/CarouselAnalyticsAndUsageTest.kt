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
import com.example.domain.DepositCalculator
import com.example.domain.DepositPayoutMode
import com.example.domain.DepositProductType
import com.example.domain.GraceMode
import com.example.domain.GracePeriodCalculator
import com.example.domain.ScheduleEventType
import com.example.domain.UsageRanker
import com.example.domain.WaterfallEventKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CarouselAnalyticsAndUsageTest {

    @Test
    fun waterfall_partialCoverageDepositBeforeCardPayment_calculatesExactShortfall() {
        val today = CalendarDate(2026, 3, 1)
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

        assertEquals(5_000_000L, snap.requiredDailyLiquidityKopecks)
        assertEquals(3_000_000L, snap.dailySavingsBalanceKopecks)
        assertEquals(3_000_000L, snap.startingLiquidLiquidityKopecks)
        assertTrue(snap.hasDeficit)
        assertEquals(2_000_000L, snap.deficitAmountKopecks)
        assertEquals(CalendarDate(2026, 3, 31), snap.peakDeficitDate)
        assertEquals(CardCoverageStatus.NEEDS_TOPUP, snap.cardCoverage[10L])
        // Strictly capped: 80k working capital vs 100k debt => 80% coverage
        assertEquals(8_000_000L, snap.carouselCapitalKopecks)
        assertEquals(0L, snap.ownCapitalKopecks)
        assertEquals(80, snap.debtCoveragePercent)
    }

    @Test
    fun waterfall_paymentBeforeDepositMaturity_requiresFullPaymentAmountOnDaily() {
        val today = CalendarDate(2026, 3, 1)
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
            principalKopecks = 6_000_000L,
            annualRateBps = 1600,
            startEpochDay = CalendarDate(2026, 2, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 3, 31).toEpochDay(),
            productType = DepositProductType.SAVINGS_DAILY.storageKey,
            payoutDay = 31
        )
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

        assertTrue(snap.requiredDailyLiquidityKopecks > 0L)
        assertTrue(snap.requiredDailyLiquidityKopecks <= 4_000_000L)
        assertFalse(snap.hasDeficit)
        assertEquals(CardCoverageStatus.COVERED_WITH_DAILY, snap.cardCoverage[11L])
        // Strictly capped carousel capital: 40k debt, 120k own funds above debt, 100% coverage (never > 100%)
        assertEquals(4_000_000L, snap.carouselCapitalKopecks)
        assertEquals(12_000_000L, snap.ownCapitalKopecks)
        assertEquals(100, snap.debtCoveragePercent)
        assertTrue(snap.calendarMonthProfitKopecks > 0L)
        assertTrue(snap.averageMonthlyProfitKopecks > 0L)
        assertTrue(snap.totalPortfolioAvgMonthProfitKopecks > snap.averageMonthlyProfitKopecks)
        assertTrue(snap.weightedAverageRateBps in 1600..1800)
    }

    @Test
    fun waterfall_doesNotDoubleCountMinPaymentAndGraceEndDebt() {
        val today = CalendarDate(2026, 3, 1)
        val card = CreditCardEntity(
            id = 20L,
            accountId = 200L,
            bankName = "ОТП Банк",
            cardName = "120 дней",
            creditLimitKopecks = 20_000_000L,
            currentDebtKopecks = 10_000_000L,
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

        val totalOutflows = snap.waterfallSteps.filter { it.deltaKopecks < 0L }.sumOf { -it.deltaKopecks }
        assertEquals(10_000_000L, totalOutflows)
        assertEquals(10_000_000L, snap.requiredDailyLiquidityKopecks)
    }

    @Test
    fun minBalanceSafeWindow_jan16ReleaseCoversCardBeforeJan29Deposit_andRespects3DayWindow() {
        // Reproduces exact user bug: card due Jan 20, min-balance payoutDay=16, fixed deposit matures Jan 29
        val minBalAccount = DepositEntity(
            id = 1L,
            bankName = "Озон Банк",
            title = "Мин. остаток 16",
            principalKopecks = 10_000_000L, // 100 000 ₽
            annualRateBps = 1800,
            startEpochDay = CalendarDate(2025, 12, 16).toEpochDay(),
            endEpochDay = CalendarDate(2026, 1, 16).toEpochDay(),
            productType = DepositProductType.SAVINGS_MIN_BALANCE.storageKey,
            payoutDay = 16,
            capitalizationEnabled = true
        )
        val fixedDeposit = DepositEntity(
            id = 2L,
            bankName = "Сбер",
            title = "Вклад 29 янв",
            principalKopecks = 12_000_000L, // 120 000 ₽
            annualRateBps = 1900,
            startEpochDay = CalendarDate(2025, 11, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 1, 29).toEpochDay(),
            productType = DepositProductType.DEPOSIT.storageKey
        )
        val card = CreditCardEntity(
            id = 10L,
            accountId = 100L,
            bankName = "Т-Банк",
            cardName = "Платинум",
            creditLimitKopecks = 20_000_000L,
            currentDebtKopecks = 10_000_000L, // 100 000 ₽ due Jan 20
            graceMode = GraceMode.PURCHASE_BASED.storageKey,
            graceDays = 50,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = CalendarDate(2025, 12, 1).toEpochDay(),
            minPaymentDay = 25,
            minPaymentPercentBps = 300,
            lastMinPaymentEpochDay = CalendarDate(2025, 12, 25).toEpochDay()
        )

        // 1. Before payout day (Jan 10): min-balance releases on Jan 16, BEFORE card due Jan 20 -> NO deficit!
        val snapBefore = CarouselAnalyticsCalculator.calculate(
            cards = listOf(card),
            deposits = listOf(minBalAccount, fixedDeposit),
            today = CalendarDate(2026, 1, 10)
        )
        assertFalse("Jan 16 release must cover Jan 20 card payment without false deficit", snapBefore.hasDeficit)
        assertEquals(0L, snapBefore.availableNowMinBalanceKopecks)
        val releaseStep = snapBefore.waterfallSteps.firstOrNull { it.kind == WaterfallEventKind.MIN_BALANCE_RELEASE }
        assertNotNull(releaseStep)
        assertEquals(CalendarDate(2026, 1, 16), releaseStep!!.date)
        assertEquals(10_000_000L, releaseStep.deltaKopecks)
        assertEquals(CardCoverageStatus.COVERED_BY_DEPOSITS, snapBefore.cardCoverage[10L])

        // 2. Inside 3-day safe withdrawal window (Jan 16 and Jan 19): immediately available, ZERO double counting!
        for (day in listOf(16, 19)) {
            val today = CalendarDate(2026, 1, day)
            val calc = DepositCalculator.calculate(minBalAccount, today)
            assertTrue("Expected safe window active on Jan $day", calc.isInSafeWithdrawalWindow)
            assertEquals(CalendarDate(2026, 1, 16), calc.safeWithdrawalWindowStart)
            assertEquals(CalendarDate(2026, 1, 19), calc.safeWithdrawalWindowEnd)

            val snapInside = CarouselAnalyticsCalculator.calculate(
                cards = listOf(card),
                deposits = listOf(minBalAccount, fixedDeposit),
                today = today
            )
            assertEquals(10_000_000L, snapInside.availableNowMinBalanceKopecks)
            assertEquals(10_000_000L, snapInside.startingLiquidLiquidityKopecks)
            assertFalse("No deficit expected during safe window on Jan $day", snapInside.hasDeficit)
            assertTrue(
                "Principal must NOT be double-counted as MIN_BALANCE_RELEASE while already inside safe window",
                snapInside.waterfallSteps.none { it.kind == WaterfallEventKind.MIN_BALANCE_RELEASE }
            )
        }

        // 3. After 3-day window closed (Jan 20): locked until Feb 16 -> deficit until Jan 29 fixed deposit matures!
        val jan20 = CalendarDate(2026, 1, 20)
        val calcAfter = DepositCalculator.calculate(minBalAccount, jan20)
        assertFalse(calcAfter.isInSafeWithdrawalWindow)
        assertEquals(CalendarDate(2026, 2, 16), calcAfter.safeWithdrawalWindowStart)
        assertEquals(CalendarDate(2026, 2, 19), calcAfter.safeWithdrawalWindowEnd)

        val snapAfter = CarouselAnalyticsCalculator.calculate(
            cards = listOf(card),
            deposits = listOf(minBalAccount, fixedDeposit),
            today = jan20
        )
        assertEquals(0L, snapAfter.availableNowMinBalanceKopecks)
        assertTrue(snapAfter.hasDeficit)
        assertEquals(CardCoverageStatus.NEEDS_TOPUP, snapAfter.cardCoverage[10L])
    }

    @Test
    fun highRateDailySavings_35PercentSocialDeposit_autoProtectedAndManualOverrideWorks() {
        val today = CalendarDate(2026, 3, 1)
        val socialDaily = DepositEntity(
            id = 1L,
            bankName = "ВТБ",
            title = "Социальный 35%",
            principalKopecks = 5_000_000L, // 50 000 ₽ at 35% (large enough to skew naive avg!)
            annualRateBps = 3500,
            startEpochDay = CalendarDate(2026, 1, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 4, 1).toEpochDay(),
            productType = DepositProductType.SAVINGS_DAILY.storageKey,
            payoutDay = 31
        )
        val normalDaily = DepositEntity(
            id = 2L,
            bankName = "Т-Банк",
            title = "Обычный 15%",
            principalKopecks = 3_000_000L, // 30 000 ₽ at 15%
            annualRateBps = 1500,
            startEpochDay = CalendarDate(2026, 1, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 4, 1).toEpochDay(),
            productType = DepositProductType.SAVINGS_DAILY.storageKey,
            payoutDay = 31
        )
        val normalDeposit = DepositEntity(
            id = 3L,
            bankName = "Сбер",
            title = "Вклад 15%",
            principalKopecks = 2_000_000L, // 20 000 ₽ at 15%
            annualRateBps = 1500,
            startEpochDay = CalendarDate(2026, 1, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 6, 1).toEpochDay(),
            productType = DepositProductType.DEPOSIT.storageKey
        )

        val snap = CarouselAnalyticsCalculator.calculate(
            cards = emptyList(),
            deposits = listOf(socialDaily, normalDaily, normalDeposit),
            today = today
        )

        // Social 35% is auto-protected (+20 pp above 15% weighted avg of other accounts!)
        assertEquals(1, snap.protectedAccounts.size)
        val protected = snap.protectedAccounts.single()
        assertEquals(1L, protected.depositId)
        assertTrue(protected.isAutoProtected)
        assertEquals(1500, protected.baselineRateBps)

        // Spendable daily-% excludes 50k social deposit, leaving only 30k
        assertEquals(8_000_000L, snap.dailySavingsTotalKopecks)
        assertEquals(5_000_000L, snap.protectedDailySavingsTotalKopecks)
        assertEquals(3_000_000L, snap.dailySavingsBalanceKopecks)
        assertEquals(3_000_000L, snap.startingLiquidLiquidityKopecks)

        // Weighted avg rate across ALL 100k = (50k*3500 + 30k*1500 + 20k*1500) / 100k = 2500 bps (25.00%)
        assertEquals(2500, snap.weightedAverageRateBps)

        // Bucket shares: 80% daily-% (weighted 27.50%), 20% fixed deposits (15.00%)
        val dailyBucket = snap.bucketSummaries.first { it.productType == DepositProductType.SAVINGS_DAILY }
        assertEquals(80, dailyBucket.sharePercent)
        assertEquals(2750, dailyBucket.weightedRateBps)
        val fixedBucket = snap.bucketSummaries.first { it.productType == DepositProductType.DEPOSIT }
        assertEquals(20, fixedBucket.sharePercent)
        assertEquals(1500, fixedBucket.weightedRateBps)

        // Single high-rate account alone -> NOT auto-protected; manual switch DOES protect it
        val soloSnap = CarouselAnalyticsCalculator.calculate(
            cards = emptyList(),
            deposits = listOf(socialDaily),
            today = today
        )
        assertTrue(soloSnap.protectedAccounts.isEmpty())
        assertEquals(5_000_000L, soloSnap.dailySavingsBalanceKopecks)

        val manualSnap = CarouselAnalyticsCalculator.calculate(
            cards = emptyList(),
            deposits = listOf(socialDaily.copy(excludeFromLiquidityBuffer = true)),
            today = today
        )
        assertEquals(1, manualSnap.protectedAccounts.size)
        assertTrue(manualSnap.protectedAccounts.single().isManualProtected)
        assertEquals(0L, manualSnap.dailySavingsBalanceKopecks)
    }

    @Test
    fun strictCarouselMath_183PercentBugRegression_capsCapitalAndProfitAtUsedDebt() {
        val today = CalendarDate(2026, 3, 1) // March has 31 days; 2026 has 365 days
        val card = CreditCardEntity(
            id = 1L,
            accountId = 1L,
            bankName = "Т-Банк",
            cardName = "Платинум",
            creditLimitKopecks = 20_000_000L,
            currentDebtKopecks = 10_000_000L, // 100 000 ₽ debt
            graceMode = GraceMode.CALENDAR_MONTH_END.storageKey,
            graceDays = 31,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = today.toEpochDay(),
            minPaymentDay = 31,
            minPaymentPercentBps = 300
        )
        // Total working capital = 183 000 ₽ (183% of debt!) all at 18.00%
        val dailyAll = DepositEntity(
            id = 2L,
            bankName = "Озон",
            title = "Ежедн. %",
            principalKopecks = 18_300_000L, // 183 000 ₽
            annualRateBps = 1800,
            startEpochDay = CalendarDate(2026, 1, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 4, 1).toEpochDay(),
            productType = DepositProductType.SAVINGS_DAILY.storageKey,
            payoutDay = 31
        )

        val snap = CarouselAnalyticsCalculator.calculate(
            cards = listOf(card),
            deposits = listOf(dailyAll),
            today = today
        )

        assertEquals(18_300_000L, snap.totalWorkingCapitalKopecks)
        assertEquals(10_000_000L, snap.carouselCapitalKopecks)
        assertEquals(8_300_000L, snap.ownCapitalKopecks)
        assertEquals(100, snap.debtCoveragePercent) // MUST be 100%, NEVER 183%!
        assertEquals(0L, snap.netCarouselPositionKopecks)
        assertEquals(8_300_000L, snap.totalPortfolioNetKopecks)
        assertEquals(1800, snap.weightedAverageRateBps)

        // Strict carousel avg monthly profit = 100 000 ₽ * 18% / 12 = 1 500 ₽ (150 000 kopecks)
        assertEquals(150_000L, snap.averageMonthlyProfitKopecks)
        // Calendar month profit (31/365) = 100 000 ₽ * 0.18 * 31 / 365 = 1 528.77 ₽
        assertTrue(abs(snap.calendarMonthProfitKopecks - 152_877L) <= 2L)
        // Total portfolio reference profit is strictly higher (from 183 000 ₽)
        assertEquals(274_500L, snap.totalPortfolioAvgMonthProfitKopecks)

        // Zero debt edge case: coverage 0%, carousel capital 0, carousel profit 0
        val zeroDebtSnap = CarouselAnalyticsCalculator.calculate(
            cards = listOf(card.copy(currentDebtKopecks = 0L)),
            deposits = listOf(dailyAll),
            today = today
        )
        assertEquals(0, zeroDebtSnap.debtCoveragePercent)
        assertEquals(0L, zeroDebtSnap.carouselCapitalKopecks)
        assertEquals(0L, zeroDebtSnap.averageMonthlyProfitKopecks)
        assertEquals(0L, zeroDebtSnap.calendarMonthProfitKopecks)
        assertEquals(18_300_000L, zeroDebtSnap.ownCapitalKopecks)
    }

    @Test
    fun plannedEndDate_modelsInWaterfallAndScheduleWithoutDoubleCounting() {
        val today = CalendarDate(2026, 1, 5)
        val plannedEnd = CalendarDate(2026, 1, 12) // earlier than next reset Jan 25!

        val minBal = DepositEntity(
            id = 1L,
            bankName = "ВТБ",
            title = "Временный мин. ост.",
            principalKopecks = 5_000_000L,
            annualRateBps = 1800,
            startEpochDay = CalendarDate(2025, 12, 25).toEpochDay(),
            endEpochDay = CalendarDate(2026, 1, 25).toEpochDay(),
            productType = DepositProductType.SAVINGS_MIN_BALANCE.storageKey,
            payoutDay = 25,
            plannedEndEpochDay = plannedEnd.toEpochDay()
        )
        val nonProtectedDaily = DepositEntity(
            id = 2L,
            bankName = "Т-Банк",
            title = "Обычный ежедн.",
            principalKopecks = 4_000_000L,
            annualRateBps = 1600,
            startEpochDay = CalendarDate(2026, 1, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 2, 1).toEpochDay(),
            productType = DepositProductType.SAVINGS_DAILY.storageKey,
            payoutDay = 31,
            plannedEndEpochDay = plannedEnd.toEpochDay()
        )
        val protectedDaily = DepositEntity(
            id = 3L,
            bankName = "Сбер",
            title = "Защищённый ежедн.",
            principalKopecks = 6_000_000L,
            annualRateBps = 2000,
            startEpochDay = CalendarDate(2026, 1, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 2, 1).toEpochDay(),
            productType = DepositProductType.SAVINGS_DAILY.storageKey,
            payoutDay = 31,
            plannedEndEpochDay = plannedEnd.toEpochDay(),
            excludeFromLiquidityBuffer = true
        )

        val snap = CarouselAnalyticsCalculator.calculate(
            cards = emptyList(),
            deposits = listOf(minBal, nonProtectedDaily, protectedDaily),
            today = today
        )

        val plannedSteps = snap.waterfallSteps.filter { it.kind == WaterfallEventKind.SAVINGS_PLANNED_END }
        // Deposit 1 (min-bal) releases ONCE on Jan 12 (no MIN_BALANCE_RELEASE on Jan 25!)
        assertEquals(1, plannedSteps.count { it.depositId == 1L })
        assertTrue(snap.waterfallSteps.none { it.depositId == 1L && it.kind == WaterfallEventKind.MIN_BALANCE_RELEASE })
        // Deposit 2 (non-protected daily) is ALREADY in startingLiquidLiquidity -> NO planned-end principal inflow!
        assertEquals(0, plannedSteps.count { it.depositId == 2L })
        // Deposit 3 (protected daily) is NOT in startingLiquidLiquidity -> releases ONCE on Jan 12!
        assertEquals(1, plannedSteps.count { it.depositId == 3L })

        // Schedule emits SAVINGS_PLANNED_END for all 3 accounts
        val schedule = GracePeriodCalculator.buildSchedule(
            cards = emptyList(),
            deposits = listOf(minBal, nonProtectedDaily, protectedDaily),
            today = today
        )
        assertEquals(3, schedule.count { it.type == ScheduleEventType.SAVINGS_PLANNED_END })
    }

    @Test
    fun stressTest_50Cards50Deposits_leapYearAndPayoutDay31_zeroOverflowAndInvariantsHold() {
        val leapToday = CalendarDate(2028, 2, 15) // 2028 is leap year (Feb has 29 days, year 366)
        val cards = (1..50).map { i ->
            val limit = if (i % 10 == 0) 0L else i * 2_000_000_00L // up to 100M ₽
            val debt = if (i % 7 == 0) 0L else (i * 500_000_00L).coerceAtMost(limit)
            val mode = when (i % 3) {
                0 -> GraceMode.CALENDAR_MONTH_END
                1 -> GraceMode.STATEMENT_BASED
                else -> GraceMode.PURCHASE_BASED
            }
            CreditCardEntity(
                id = i.toLong(),
                accountId = i.toLong(),
                bankName = "Банк $i",
                cardName = "Карта $i",
                creditLimitKopecks = limit,
                currentDebtKopecks = debt,
                graceMode = mode.storageKey,
                graceDays = 30 + (i % 150),
                statementDay = 1 + (i % 31),
                paymentPeriodDays = 10 + (i % 30),
                graceStartEpochDay = leapToday.plusDays(-(i % 45)).toEpochDay(),
                minPaymentDay = 1 + (i % 31),
                minPaymentPercentBps = 300 + (i % 500)
            )
        }

        val deposits = (1..50).map { i ->
            val type = when (i % 3) {
                0 -> DepositProductType.DEPOSIT
                1 -> DepositProductType.SAVINGS_DAILY
                else -> DepositProductType.SAVINGS_MIN_BALANCE
            }
            DepositEntity(
                id = (100 + i).toLong(),
                bankName = "Банк $i",
                title = "Продукт $i",
                principalKopecks = i * 400_000_00L, // up to 20M ₽ each
                annualRateBps = if (i == 1) 3500 else 1000 + (i % 12) * 100,
                startEpochDay = leapToday.plusDays(-20 - i).toEpochDay(),
                endEpochDay = leapToday.plusDays(15 + i).toEpochDay(),
                payoutMode = DepositPayoutMode.MONTHLY_CAPITALIZATION.storageKey,
                productType = type.storageKey,
                payoutDay = if (i % 2 == 0) 31 else (1 + (i % 28)),
                promoRateBps = if (i % 5 == 0) 2400 else null,
                promoEndEpochDay = if (i % 5 == 0) leapToday.plusDays(if (i % 10 == 0) -5 else 25).toEpochDay() else null,
                plannedEndEpochDay = if (i % 4 == 0) leapToday.plusDays(10 + (i % 40)).toEpochDay() else null,
                excludeFromLiquidityBuffer = (i % 11 == 0),
                isClosed = (i % 13 == 0)
            )
        }

        val snap = CarouselAnalyticsCalculator.calculate(
            cards = cards,
            deposits = deposits,
            today = leapToday
        )

        assertTrue(snap.debtCoveragePercent in 0..100)
        assertTrue(snap.creditUtilizationPercent in 0..100)
        assertEquals(minOf(snap.totalWorkingCapitalKopecks, snap.totalCreditDebtKopecks), snap.carouselCapitalKopecks)
        assertTrue(snap.ownCapitalKopecks >= 0L)
        assertTrue(snap.calendarMonthProfitKopecks >= 0L)
        assertTrue(snap.averageMonthlyProfitKopecks >= 0L)
        assertTrue(snap.startingLiquidLiquidityKopecks >= 0L)
        assertEquals(
            snap.dailySavingsBalanceKopecks + snap.availableNowMinBalanceKopecks,
            snap.startingLiquidLiquidityKopecks
        )
        // Verify leap-year payoutDay=31 safe window lands on March 1..March 4, 2028
        val feb31Dep = deposits.first { it.productType == DepositProductType.SAVINGS_MIN_BALANCE.storageKey && it.payoutDay == 31 }
        val feb31Calc = DepositCalculator.calculate(feb31Dep, leapToday)
        assertEquals(CalendarDate(2028, 3, 1), feb31Calc.safeWithdrawalWindowStart)
        assertEquals(CalendarDate(2028, 3, 4), feb31Calc.safeWithdrawalWindowEnd)
        assertFalse(feb31Calc.isInSafeWithdrawalWindow)

        // Schedule builder handles all 100 items without crashing
        val schedule = GracePeriodCalculator.buildSchedule(cards, deposits, leapToday)
        assertTrue(schedule.isNotEmpty())
        assertNull(schedule.firstOrNull { it.amountKopecks < 0L })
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
