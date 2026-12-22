package com.example

import com.example.data.local.CreditCardEntity
import com.example.data.local.DepositEntity
import com.example.domain.CalendarDate
import com.example.domain.CreditCardPresets
import com.example.domain.DepositCalculator
import com.example.domain.DepositPayoutMode
import com.example.domain.GraceMode
import com.example.domain.GracePeriodCalculator
import com.example.domain.GraceUrgency
import com.example.domain.MoneyFormatter
import com.example.ui.components.applyKeypadKey
import org.junit.Assert.assertEquals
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
                val graceStart = if (preset.graceMode == GraceMode.STATEMENT_BASED) {
                    GracePeriodCalculator.statementCycleStartFor(today, preset.statementDay).toEpochDay()
                } else {
                    today.toEpochDay()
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
                    "Preset ${preset.id} on $today must have positive grace days remaining",
                    (status.daysToGraceEnd ?: 0) > 0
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
}
