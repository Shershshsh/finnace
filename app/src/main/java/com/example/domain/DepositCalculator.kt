package com.example.domain

import com.example.data.local.DepositEntity
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

enum class DepositPayoutMode(val storageKey: String, val titleRu: String) {
    END_OF_TERM("END_OF_TERM", "В конце срока"),
    MONTHLY_CAPITALIZATION("MONTHLY_CAPITALIZATION", "Ежемесячная капитализация"),
    MONTHLY_PAYOUT("MONTHLY_PAYOUT", "Выплата процентов каждый месяц");

    companion object {
        fun fromKey(key: String): DepositPayoutMode =
            entries.firstOrNull { it.storageKey == key } ?: END_OF_TERM
    }
}

data class DepositCalculation(
    val deposit: DepositEntity,
    val startDate: CalendarDate,
    val endDate: CalendarDate,
    val totalDays: Int,
    val elapsedDays: Int,
    val daysRemaining: Int,
    val progressFraction: Float,
    val projectedProfitKopecks: Long,
    val totalAtMaturityKopecks: Long,
    val payoutMode: DepositPayoutMode,
    val isMatured: Boolean
)

object DepositCalculator {

    private val MC = MathContext(12, RoundingMode.HALF_UP)

    fun calculate(
        deposit: DepositEntity,
        today: CalendarDate = CalendarDate.today()
    ): DepositCalculation {
        val start = CalendarDate.fromEpochDay(deposit.startEpochDay)
        val end = CalendarDate.fromEpochDay(deposit.endEpochDay)
        val totalDays = start.daysUntil(end).coerceAtLeast(1)
        val elapsedDays = start.daysUntil(today).coerceIn(0, totalDays)
        val daysRemaining = today.daysUntil(end)
        val progress = (elapsedDays.toFloat() / totalDays.toFloat()).coerceIn(0f, 1f)
        val payoutMode = DepositPayoutMode.fromKey(deposit.payoutMode)

        val profit = calculateProfitKopecks(
            principalKopecks = deposit.principalKopecks,
            annualRateBps = deposit.annualRateBps,
            startDate = start,
            endDate = end,
            mode = payoutMode
        )

        return DepositCalculation(
            deposit = deposit,
            startDate = start,
            endDate = end,
            totalDays = totalDays,
            elapsedDays = elapsedDays,
            daysRemaining = daysRemaining,
            progressFraction = progress,
            projectedProfitKopecks = profit,
            totalAtMaturityKopecks = deposit.principalKopecks + profit,
            payoutMode = payoutMode,
            isMatured = daysRemaining <= 0
        )
    }

    /**
     * Exact calendar-date profit calculation supporting actual days per year (365/366)
     * and real month-by-month compounding for MONTHLY_CAPITALIZATION.
     */
    fun calculateProfitKopecks(
        principalKopecks: Long,
        annualRateBps: Int,
        startDate: CalendarDate,
        endDate: CalendarDate,
        mode: DepositPayoutMode
    ): Long {
        if (principalKopecks <= 0L || annualRateBps <= 0 || endDate <= startDate) return 0L
        val principal = BigDecimal(principalKopecks)
        val annualRate = BigDecimal(annualRateBps).divide(BigDecimal(10000), MC)

        return when (mode) {
            DepositPayoutMode.END_OF_TERM, DepositPayoutMode.MONTHLY_PAYOUT -> {
                accrueSimpleInterestAcrossYears(principal, annualRate, startDate, endDate)
                    .setScale(0, RoundingMode.HALF_UP)
                    .toLong()
            }
            DepositPayoutMode.MONTHLY_CAPITALIZATION -> {
                var balance = principal
                var cursor = startDate
                var monthIdx = 1
                while (cursor < endDate && monthIdx <= 600) {
                    val nextPeriodEnd = minOf(startDate.plusMonths(monthIdx), endDate)
                    if (nextPeriodEnd <= cursor) break
                    val periodInterest = accrueSimpleInterestAcrossYears(
                        balance = balance,
                        annualRate = annualRate,
                        from = cursor,
                        to = nextPeriodEnd
                    )
                    balance = balance.add(periodInterest, MC)
                    cursor = nextPeriodEnd
                    monthIdx++
                }
                balance.subtract(principal).setScale(0, RoundingMode.HALF_UP).toLong()
            }
        }
    }

    /**
     * Convenience overload when only totalDays is known (anchors to a non-leap year).
     */
    fun calculateProfitKopecks(
        principalKopecks: Long,
        annualRateBps: Int,
        totalDays: Int,
        mode: DepositPayoutMode
    ): Long {
        if (totalDays <= 0) return 0L
        val anchorStart = CalendarDate(2026, 1, 1)
        return calculateProfitKopecks(
            principalKopecks = principalKopecks,
            annualRateBps = annualRateBps,
            startDate = anchorStart,
            endDate = anchorStart.plusDays(totalDays),
            mode = mode
        )
    }

    /**
     * Computes exact simple interest between [from] (exclusive of start day, standard Russian bank
     * ACT/ACT convention: count of days = from.daysUntil(to)) splitting across calendar year boundaries
     * so leap years divide by 366 and non-leap years divide by 365.
     */
    private fun accrueSimpleInterestAcrossYears(
        balance: BigDecimal,
        annualRate: BigDecimal,
        from: CalendarDate,
        to: CalendarDate
    ): BigDecimal {
        if (to <= from) return BigDecimal.ZERO
        var accrued = BigDecimal.ZERO
        var cursor = from
        while (cursor < to) {
            val yearBoundary = CalendarDate(cursor.year + 1, 1, 1)
            val segmentEnd = minOf(yearBoundary, to)
            val segmentDays = cursor.daysUntil(segmentEnd)
            val yearBasis = CalendarDate.daysInYear(cursor.year)
            if (segmentDays > 0) {
                val segmentInterest = balance
                    .multiply(annualRate, MC)
                    .multiply(BigDecimal(segmentDays), MC)
                    .divide(BigDecimal(yearBasis), MC)
                accrued = accrued.add(segmentInterest, MC)
            }
            cursor = segmentEnd
        }
        return accrued
    }
}
