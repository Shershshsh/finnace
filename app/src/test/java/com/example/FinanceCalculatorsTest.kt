package com.example

import com.example.data.local.CreditCardEntity
import com.example.data.local.DepositEntity
import com.example.data.local.SavingsMovementEntity
import com.example.domain.CalendarDate
import com.example.domain.CreditCardPresets
import com.example.domain.DepositCalculator
import com.example.domain.DepositPayoutMode
import com.example.domain.DepositProductType
import com.example.domain.GraceMode
import com.example.domain.GracePeriodCalculator
import com.example.domain.GraceUrgency
import com.example.domain.MoneyFormatter
import com.example.domain.ScheduleEventType
import com.example.ui.components.applyKeypadKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceCalculatorsTest {

    @Test
    fun moneyFormatter_exactKopecksAndEdgeCaseExpressions() {
        assertEquals(159050L, MoneyFormatter.evaluateExpressionToKopecks("1250,50+340"))
        assertEquals(9999L, MoneyFormatter.evaluateExpressionToKopecks("100-0,01"))
        assertEquals("1\u00A0250,50 ₽", MoneyFormatter.formatKopecks(125050L))
        assertEquals("10\u00A0000 ₽", MoneyFormatter.formatKopecks(1_000_000L))
        assertEquals(2150, MoneyFormatter.parseRateToBps("21,5"))

        // Strict evaluation rejects dangling operators, malformed tokens, and huge overflows
        assertNull(MoneyFormatter.evaluateExpressionToKopecks("500+", allowTrailingOperator = false))
        assertNull(MoneyFormatter.evaluateExpressionToKopecks("500-", allowTrailingOperator = false))
        assertEquals(50000L, MoneyFormatter.evaluateExpressionToKopecks("500+", allowTrailingOperator = true))
        assertNull(MoneyFormatter.evaluateExpressionToKopecks("500++10"))
        assertNull(MoneyFormatter.evaluateExpressionToKopecks("."))
        assertNull(MoneyFormatter.evaluateExpressionToKopecks("99999999999999999"))

        // Compact sign formatting
        assertEquals("+150 тыс ₽", MoneyFormatter.formatCompactKopecks(15_000_000L, showSign = true))
        assertEquals("−1,3 млн ₽", MoneyFormatter.formatCompactKopecks(-125_000_000L, showSign = true))

        // Negative balance editable string round-trip (overdraft preservation)
        assertEquals("-500,50", MoneyFormatter.kopecksToEditableString(-50_050L))
        assertEquals(-50_050L, MoneyFormatter.parseRublesToKopecks("-500,50"))
        assertEquals("-1000", MoneyFormatter.kopecksToEditableString(-100_000L))
        assertEquals(-100_000L, MoneyFormatter.parseRublesToKopecks("-1000"))
        assertEquals("0", MoneyFormatter.kopecksToEditableString(0L))
        assertEquals("12,05", MoneyFormatter.kopecksToEditableString(1205L))
        assertEquals("-0,05", MoneyFormatter.kopecksToEditableString(-5L))
        assertEquals(-5L, MoneyFormatter.parseRublesToKopecks("-0,05"))
    }

    @Test
    fun keypadHelper_handlesLeadingZerosAndDecimalPrecision() {
        assertEquals("5", applyKeypadKey("0", "5"))
        assertEquals("0", applyKeypadKey("0", "0"))
        assertEquals("0", applyKeypadKey("0", "00"))
        assertEquals("0", applyKeypadKey("", "00"))
        assertEquals("0,", applyKeypadKey("", ","))
        assertEquals("12,34", applyKeypadKey("12,34", "5"))
        assertEquals("12,30", applyKeypadKey("12,3", "00"))
        assertEquals("500-", applyKeypadKey("500+", "-"))
    }

    @Test
    fun allBankPresets_newlyAddedCardToday_neverShowsPhantomOverdue() {
        val sampleDates = listOf(
            CalendarDate(2026, 1, 1),
            CalendarDate(2026, 2, 28),
            CalendarDate(2026, 3, 15),
            CalendarDate(2026, 7, 20),
            CalendarDate(2026, 12, 21),
            CalendarDate(2026, 12, 31),
            CalendarDate(2028, 2, 29) // Leap day
        )

        for (today in sampleDates) {
            for (preset in CreditCardPresets.allPresets) {
                val graceStart = when (preset.graceMode) {
                    GraceMode.STATEMENT_BASED -> GracePeriodCalculator.statementCycleStartFor(today, preset.statementDay).toEpochDay()
                    GraceMode.PURCHASE_BASED -> today.toEpochDay()
                    GraceMode.CALENDAR_MONTH_END -> CalendarDate(today.year, today.month, 1).toEpochDay()
                }
                val settled = GracePeriodCalculator.computeInitialSettledMinPaymentEpochDay(
                    mode = preset.graceMode,
                    graceDays = preset.graceDays,
                    statementDay = preset.statementDay,
                    paymentPeriodDays = preset.paymentPeriodDays,
                    minPaymentDay = preset.minPaymentDay,
                    graceStartEpochDay = graceStart,
                    today = today
                )
                val card = CreditCardEntity(
                    id = 1,
                    accountId = 1,
                    bankName = preset.bankName,
                    cardName = preset.cardName,
                    creditLimitKopecks = 10_000_000L,
                    currentDebtKopecks = 3_000_000L,
                    graceMode = preset.graceMode.storageKey,
                    graceDays = preset.graceDays,
                    statementDay = preset.statementDay,
                    paymentPeriodDays = preset.paymentPeriodDays,
                    graceStartEpochDay = graceStart,
                    minPaymentDay = preset.minPaymentDay,
                    minPaymentPercentBps = preset.minPaymentPercentBps,
                    lastMinPaymentEpochDay = settled
                )
                val status = GracePeriodCalculator.calculateCardStatus(card, today)
                assertNotEquals(
                    "Preset ${preset.id} on $today must NOT be overdue when newly added",
                    GraceUrgency.OVERDUE,
                    status.urgency
                )
                status.daysToMinPayment?.let { days ->
                    assertTrue(
                        "Preset ${preset.id} on $today had negative daysToMinPayment=$days",
                        days >= 0
                    )
                }
                assertTrue(
                    "Preset ${preset.id} on $today must have non-negative grace days remaining",
                    (status.daysToGraceEnd ?: -1) >= 0
                )
            }
        }
    }

    @Test
    fun onboardingExistingOlderDebt_settlesPastMonthsWithoutSkippingFutureDueDate() {
        val today = CalendarDate(2026, 12, 21)

        // Statement-based Sber 120 started Oct 1, paymentWindow = 25 (Dec 1 stmt due Dec 26 — FUTURE!)
        val stmtStart = CalendarDate(2026, 10, 1).toEpochDay()
        val settledStmt = GracePeriodCalculator.computeInitialSettledMinPaymentEpochDay(
            mode = GraceMode.STATEMENT_BASED,
            graceDays = 120,
            statementDay = 1,
            paymentPeriodDays = 25,
            minPaymentDay = 25,
            graceStartEpochDay = stmtStart,
            today = today
        )
        val sberCard = CreditCardEntity(
            id = 1,
            accountId = 1,
            bankName = "Сбер",
            cardName = "СберКарта 120",
            creditLimitKopecks = 10_000_000L,
            currentDebtKopecks = 2_000_000L,
            graceMode = GraceMode.STATEMENT_BASED.storageKey,
            graceDays = 120,
            statementDay = 1,
            paymentPeriodDays = 25,
            graceStartEpochDay = stmtStart,
            minPaymentPercentBps = 300,
            lastMinPaymentEpochDay = settledStmt
        )
        val sberStatus = GracePeriodCalculator.calculateCardStatus(sberCard, today)
        // Nov 1 stmt (due Nov 26) settled, Dec 1 stmt (due Dec 26) STILL ACTIVE in 5 days!
        assertEquals(CalendarDate(2026, 12, 26), sberStatus.nextMinPaymentDate)
        assertEquals(5, sberStatus.daysToMinPayment)
        assertEquals(GraceUrgency.URGENT, sberStatus.urgency)

        // Purchase-based Alfa 365 started Oct 15, minPayDay = 20 (Nov 20 & Dec 20 past -> next Jan 20)
        val purchStart = CalendarDate(2026, 10, 15).toEpochDay()
        val settledPurch = GracePeriodCalculator.computeInitialSettledMinPaymentEpochDay(
            mode = GraceMode.PURCHASE_BASED,
            graceDays = 365,
            statementDay = 1,
            paymentPeriodDays = 20,
            minPaymentDay = 20,
            graceStartEpochDay = purchStart,
            today = today
        )
        val alfaCard = CreditCardEntity(
            id = 2,
            accountId = 2,
            bankName = "Альфа-Банк",
            cardName = "365 дней",
            creditLimitKopecks = 15_000_000L,
            currentDebtKopecks = 5_000_000L,
            graceMode = GraceMode.PURCHASE_BASED.storageKey,
            graceDays = 365,
            graceStartEpochDay = purchStart,
            minPaymentDay = 20,
            minPaymentPercentBps = 300,
            lastMinPaymentEpochDay = settledPurch
        )
        val alfaStatus = GracePeriodCalculator.calculateCardStatus(alfaCard, today)
        assertEquals(CalendarDate(2027, 1, 20), alfaStatus.nextMinPaymentDate)
        assertEquals(GraceUrgency.SAFE, alfaStatus.urgency)
    }

    @Test
    fun gracePeriodCalculator_detectsRealOverdueAndAdvancesAfterPayment() {
        // OTP 120 started Dec 1: first statement closes Jan 1, due Jan 21
        val cycleStart = CalendarDate(2026, 12, 1)
        val card = CreditCardEntity(
            id = 1,
            accountId = 10,
            bankName = "ОТП Банк",
            cardName = "120 дней",
            creditLimitKopecks = 10_000_000L,
            currentDebtKopecks = 2_000_000L,
            graceMode = GraceMode.STATEMENT_BASED.storageKey,
            graceDays = 120,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = cycleStart.toEpochDay(),
            minPaymentPercentBps = 300
        )

        // On Dec 21: safe, first min payment is Jan 21 (31 days away)
        val dec21 = GracePeriodCalculator.calculateCardStatus(card, CalendarDate(2026, 12, 21))
        assertEquals(CalendarDate(2027, 1, 21), dec21.nextMinPaymentDate)
        assertEquals(31, dec21.daysToMinPayment)
        assertEquals(GraceUrgency.SAFE, dec21.urgency)

        // On Jan 25 without payment: genuinely overdue by 4 days!
        val jan25 = GracePeriodCalculator.calculateCardStatus(card, CalendarDate(2027, 1, 25))
        assertEquals(CalendarDate(2027, 1, 21), jan25.nextMinPaymentDate)
        assertEquals(-4, jan25.daysToMinPayment)
        assertEquals(GraceUrgency.OVERDUE, jan25.urgency)

        // After marking Jan payment paid on Jan 25 -> advances cleanly to Feb 21!
        val paidCard = card.copy(lastMinPaymentEpochDay = CalendarDate(2027, 1, 25).toEpochDay())
        val afterPay = GracePeriodCalculator.calculateCardStatus(paidCard, CalendarDate(2027, 1, 25))
        assertEquals(CalendarDate(2027, 2, 21), afterPay.nextMinPaymentDate)
        assertEquals(GraceUrgency.SAFE, afterPay.urgency)
    }

    @Test
    fun depositCalculator_exactCalendarCapitalizationAndLeapYear() {
        val start = CalendarDate(2026, 1, 1)
        val end = CalendarDate(2027, 1, 1) // 365 days (non-leap)
        val simpleDeposit = DepositEntity(
            id = 1,
            bankName = "Сбер",
            title = "СберВклад",
            principalKopecks = 10_000_000L, // 100 000 ₽
            annualRateBps = 2000, // 20%
            startEpochDay = start.toEpochDay(),
            endEpochDay = end.toEpochDay(),
            payoutMode = DepositPayoutMode.END_OF_TERM.storageKey
        )
        val simpleCalc = DepositCalculator.calculate(simpleDeposit, start)
        assertEquals(2_000_000L, simpleCalc.projectedProfitKopecks) // Exact 20 000,00 ₽

        // Leap year 2028 (366/366) -> also exact 20 000,00 ₽!
        val leapDeposit = simpleDeposit.copy(
            startEpochDay = CalendarDate(2028, 1, 1).toEpochDay(),
            endEpochDay = CalendarDate(2029, 1, 1).toEpochDay()
        )
        assertEquals(
            2_000_000L,
            DepositCalculator.calculate(leapDeposit, CalendarDate(2028, 1, 1)).projectedProfitKopecks
        )

        // Monthly capitalization over exact 12 calendar months (should be ~21 939 ₽, NOT inflated ~22 269 ₽)
        val compoundDeposit = simpleDeposit.copy(
            payoutMode = DepositPayoutMode.MONTHLY_CAPITALIZATION.storageKey
        )
        val compoundProfit = DepositCalculator.calculate(compoundDeposit, start).projectedProfitKopecks
        assertTrue("Expected compound profit ~21939₽, got $compoundProfit", compoundProfit in 2_190_000L..2_199_000L)

        // Old expired deposits (>30 days ago) excluded from upcoming 90-day schedule
        val ancientDeposit = simpleDeposit.copy(
            id = 9,
            startEpochDay = CalendarDate(2025, 1, 1).toEpochDay(),
            endEpochDay = CalendarDate(2026, 1, 1).toEpochDay()
        )
        val schedule = GracePeriodCalculator.buildSchedule(
            cards = emptyList(),
            deposits = listOf(ancientDeposit),
            today = CalendarDate(2026, 12, 21)
        )
        assertTrue(schedule.isEmpty())
    }

    @Test
    fun calendarDate_utcRoundTripAndLeapDays() {
        val leapDay = CalendarDate(2028, 2, 29)
        assertEquals(leapDay, CalendarDate.fromUtcMillis(leapDay.toUtcMidnightMillis()))
        assertEquals(CalendarDate(2026, 2, 28), CalendarDate(2026, 1, 31).plusMonths(1))
        assertEquals(CalendarDate(2028, 2, 29), CalendarDate(2028, 1, 31).plusMonths(1))
        assertNotNull(CalendarDate.parseNumeric("29.02.2028"))
        assertNull(CalendarDate.parseNumeric("29.02.2026"))
    }

    @Test
    fun wbCashPreset_calendarMonthEndHandles28_29_30_31DayMonthsAndOverdue() {
        val wbPreset = CreditCardPresets.allPresets.single { it.bankName == "ВБ Банк" }
        assertEquals("wb_cash", wbPreset.id)
        assertEquals("WB Кэш", wbPreset.cardName)
        assertEquals(GraceMode.CALENDAR_MONTH_END, wbPreset.graceMode)

        fun wbCard(anchor: CalendarDate) = CreditCardEntity(
            id = 5L,
            accountId = 50L,
            bankName = wbPreset.bankName,
            cardName = wbPreset.cardName,
            creditLimitKopecks = 10_000_000L,
            currentDebtKopecks = 2_000_000L,
            graceMode = wbPreset.graceMode.storageKey,
            graceDays = wbPreset.graceDays,
            statementDay = wbPreset.statementDay,
            paymentPeriodDays = wbPreset.paymentPeriodDays,
            graceStartEpochDay = anchor.toEpochDay(),
            minPaymentDay = wbPreset.minPaymentDay,
            minPaymentPercentBps = wbPreset.minPaymentPercentBps
        )

        // Non-leap February 2026 -> grace ends Feb 28
        val febSafe = GracePeriodCalculator.calculateCardStatus(wbCard(CalendarDate(2026, 2, 1)), CalendarDate(2026, 2, 10))
        assertEquals(CalendarDate(2026, 2, 28), febSafe.graceEndDate)
        assertEquals(18, febSafe.daysToGraceEnd)
        assertNull(febSafe.nextMinPaymentDate)
        assertEquals(GraceUrgency.SAFE, febSafe.urgency)

        val febUpcoming = GracePeriodCalculator.calculateCardStatus(wbCard(CalendarDate(2026, 2, 10)), CalendarDate(2026, 2, 15))
        assertEquals(CalendarDate(2026, 2, 28), febUpcoming.graceEndDate)
        assertEquals(13, febUpcoming.daysToGraceEnd)
        assertEquals(GraceUrgency.UPCOMING, febUpcoming.urgency)

        // Leap February 2028 -> grace ends Feb 29
        val leapFebStatus = GracePeriodCalculator.calculateCardStatus(wbCard(CalendarDate(2028, 2, 5)), CalendarDate(2028, 2, 25))
        assertEquals(CalendarDate(2028, 2, 29), leapFebStatus.graceEndDate)
        assertEquals(4, leapFebStatus.daysToGraceEnd)
        assertEquals(GraceUrgency.URGENT, leapFebStatus.urgency)

        // April 30-day month -> grace ends Apr 30
        val aprStatus = GracePeriodCalculator.calculateCardStatus(wbCard(CalendarDate(2026, 4, 1)), CalendarDate(2026, 4, 20))
        assertEquals(CalendarDate(2026, 4, 30), aprStatus.graceEndDate)
        assertEquals(10, aprStatus.daysToGraceEnd)

        // Overdue on May 1 if April debt wasn't repaid by Apr 30
        val mayOverdue = GracePeriodCalculator.calculateCardStatus(wbCard(CalendarDate(2026, 4, 1)), CalendarDate(2026, 5, 1))
        assertEquals(CalendarDate(2026, 4, 30), mayOverdue.graceEndDate)
        assertEquals(-1, mayOverdue.daysToGraceEnd)
        assertEquals(GraceUrgency.OVERDUE, mayOverdue.urgency)
    }

    @Test
    fun savingsDaily_tracksDailyMovementsAndPromoToBaseRateTransition() {
        val openDate = CalendarDate(2026, 3, 1)
        val today = CalendarDate(2026, 3, 16)
        // Current balance = 150 000 ₽ (started at 100 000 ₽, +100 000 ₽ on Mar 11, -50 000 ₽ on Mar 16)
        val savings = DepositEntity(
            id = 20L,
            bankName = "Т-Банк",
            title = "Накопительный",
            principalKopecks = 15_000_000L, // 150 000 ₽
            annualRateBps = 1400, // 14% base
            startEpochDay = openDate.toEpochDay(),
            endEpochDay = CalendarDate(2026, 3, 31).toEpochDay(),
            productType = DepositProductType.SAVINGS_DAILY.storageKey,
            payoutDay = 31,
            promoRateBps = 2000, // 20% promo until Mar 20 inclusive
            promoEndEpochDay = CalendarDate(2026, 3, 20).toEpochDay(),
            capitalizationEnabled = true
        )
        val movements = listOf(
            SavingsMovementEntity(id = 1L, depositId = 20L, amountDeltaKopecks = 10_000_000L, epochDay = CalendarDate(2026, 3, 11).toEpochDay()),
            SavingsMovementEntity(id = 2L, depositId = 20L, amountDeltaKopecks = -5_000_000L, epochDay = CalendarDate(2026, 3, 16).toEpochDay())
        )

        val calc = DepositCalculator.calculate(savings, today, movements)
        assertEquals(DepositProductType.SAVINGS_DAILY, calc.productType)
        assertEquals(2000, calc.effectiveRateBps)
        assertTrue(calc.isPromoActive)
        assertEquals(4, calc.daysToPromoEnd)
        assertEquals(CalendarDate(2026, 3, 1), calc.periodStartDate)
        assertEquals(CalendarDate(2026, 3, 31), calc.nextPayoutDate)
        assertEquals(15, calc.daysToPayout)

        // Exact expected profit:
        // Mar 1..10 (10d): 100k @ 20%
        // Mar 11..15 (5d): 200k @ 20%
        // Mar 16..20 (5d): 150k @ 20%
        // Mar 21..31 (11d): 150k @ 14%
        // Total = (10*100k*0.20 + 5*200k*0.20 + 5*150k*0.20 + 11*150k*0.14) / 365
        //       = (200k + 200k + 150k + 231k) / 365 = 781 000 / 365 ≈ 2139.73 ₽ = 213_973 kopecks
        assertTrue(
            "Expected daily savings profit ~213973 kop, got ${calc.projectedProfitKopecks}",
            calc.projectedProfitKopecks in 213_900L..214_050L
        )
        assertTrue("Accrued so far must be less than full period projection", calc.accruedSoFarKopecks in 100_000L..140_000L)

        // Schedule emits both SAVINGS_PAYOUT and SAVINGS_PROMO_END
        val events = GracePeriodCalculator.buildSchedule(
            cards = emptyList(),
            deposits = listOf(savings),
            today = today,
            movementsByDepositId = mapOf(20L to movements)
        )
        assertTrue(events.any { it.type == ScheduleEventType.SAVINGS_PAYOUT && it.date == CalendarDate(2026, 3, 31) })
        assertTrue(events.any { it.type == ScheduleEventType.SAVINGS_PROMO_END && it.date == CalendarDate(2026, 3, 20) })

        // On Mar 25 promo has expired -> effective rate drops to 14%
        val afterPromo = DepositCalculator.calculate(savings, CalendarDate(2026, 3, 25), movements)
        assertFalse(afterPromo.isPromoActive)
        assertEquals(1400, afterPromo.effectiveRateBps)
    }

    @Test
    fun savingsMinBalance_topUpDoesNotInflateCurrentPeriodAndWithdrawalShowsLossImpact() {
        val openDate = CalendarDate(2026, 3, 1)
        val today = CalendarDate(2026, 3, 15)
        // Opened with 100 000 ₽ on Mar 1, topped up +50 000 ₽ on Mar 10 -> current balance 150 000 ₽, min balance still 100 000 ₽!
        val minBalAccount = DepositEntity(
            id = 30L,
            bankName = "Сбер",
            title = "Накопительный счёт",
            principalKopecks = 15_000_000L, // 150 000 ₽
            annualRateBps = 1800, // 18%
            startEpochDay = openDate.toEpochDay(),
            endEpochDay = CalendarDate(2026, 3, 31).toEpochDay(),
            productType = DepositProductType.SAVINGS_MIN_BALANCE.storageKey,
            payoutDay = 31
        )
        val movements = listOf(
            SavingsMovementEntity(id = 10L, depositId = 30L, amountDeltaKopecks = 5_000_000L, epochDay = CalendarDate(2026, 3, 10).toEpochDay())
        )

        val calc = DepositCalculator.calculate(minBalAccount, today, movements)
        assertEquals(10_000_000L, calc.minBalanceInPeriodKopecks) // Mid-month top-up didn't raise min balance!
        // Projected profit for current period = 100k * 18% * 31/365 ≈ 1528.77 ₽ = 152_877 kop
        assertTrue(
            "Current period profit should be on 100k min balance (~152877 kop), got ${calc.projectedProfitKopecks}",
            calc.projectedProfitKopecks in 152_800L..152_950L
        )
        // Next period projection is based on full 150k balance -> significantly higher!
        assertTrue((calc.nextPeriodProjectedProfitKopecks ?: 0L) > calc.projectedProfitKopecks)

        // Simulating a withdrawal of 80 000 ₽ on Mar 15 -> balance drops to 70 000 ₽ (< 100 000 ₽ min balance!)
        val impact = DepositCalculator.estimateMinBalanceWithdrawalImpact(
            deposit = minBalAccount,
            movements = movements,
            withdrawalKopecks = 8_000_000L,
            onDate = today,
            today = today
        )
        assertEquals(10_000_000L, impact.oldMinBalanceKopecks)
        assertEquals(7_000_000L, impact.newMinBalanceKopecks)
        // Loss = 30k * 18% * 31/365 ≈ 458.63 ₽ = 45_863 kop
        assertTrue("Expected lost interest ~45863 kop, got ${impact.lostInterestKopecks}", impact.lostInterestKopecks in 45_800L..45_950L)
        assertEquals(CalendarDate(2026, 4, 1), impact.safeWithdrawalDate)

        // Simulating a withdrawal of 40 000 ₽ -> balance stays 110 000 ₽ (>= 100 000 ₽) -> 0 interest loss!
        val safeImpact = DepositCalculator.estimateMinBalanceWithdrawalImpact(
            deposit = minBalAccount,
            movements = movements,
            withdrawalKopecks = 4_000_000L,
            onDate = today,
            today = today
        )
        assertEquals(0L, safeImpact.lostInterestKopecks)
    }
}
