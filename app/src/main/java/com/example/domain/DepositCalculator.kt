package com.example.domain

import com.example.data.local.DepositEntity
import com.example.data.local.SavingsMovementEntity
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

enum class DepositProductType(
    val storageKey: String,
    val shortTitleRu: String,
    val badgeRu: String,
    val subtitleRu: String
) {
    DEPOSIT(
        storageKey = "DEPOSIT",
        shortTitleRu = "Вклад",
        badgeRu = "Вклад",
        subtitleRu = "Фиксированный срок и ставка"
    ),
    SAVINGS_DAILY(
        storageKey = "SAVINGS_DAILY",
        shortTitleRu = "Ежедневный %",
        badgeRu = "Счёт · ежедн. %",
        subtitleRu = "Проценты каждый день на фактический остаток"
    ),
    SAVINGS_MIN_BALANCE(
        storageKey = "SAVINGS_MIN_BALANCE",
        shortTitleRu = "Мин. остаток",
        badgeRu = "Счёт · мин. ост.",
        subtitleRu = "Проценты за период на минимальный остаток"
    );

    val isSavings: Boolean get() = this != DEPOSIT

    companion object {
        fun fromKey(key: String?): DepositProductType =
            entries.firstOrNull { it.storageKey == key } ?: DEPOSIT
    }
}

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
    val productType: DepositProductType,
    val startDate: CalendarDate,
    val endDate: CalendarDate,
    val totalDays: Int,
    val elapsedDays: Int,
    val daysRemaining: Int,
    val progressFraction: Float,
    val projectedProfitKopecks: Long,
    val totalAtMaturityKopecks: Long,
    val payoutMode: DepositPayoutMode,
    val isMatured: Boolean,
    // Savings-specific metrics (null / zero for fixed-term DEPOSIT)
    val effectiveRateBps: Int = deposit.annualRateBps,
    val isPromoActive: Boolean = false,
    val promoEndDate: CalendarDate? = null,
    val daysToPromoEnd: Int? = null,
    val periodStartDate: CalendarDate? = null,
    val nextPayoutDate: CalendarDate? = null,
    val daysToPayout: Int? = null,
    val accruedSoFarKopecks: Long = 0L,
    val minBalanceInPeriodKopecks: Long? = null,
    val nextPeriodProjectedProfitKopecks: Long? = null,
    val movements: List<SavingsMovementEntity> = emptyList(),
    val plannedEndDate: CalendarDate? = null,
    val daysToPlannedEnd: Int? = null,
    val safeWithdrawalWindowStart: CalendarDate? = null,
    val safeWithdrawalWindowEnd: CalendarDate? = null,
    val isInSafeWithdrawalWindow: Boolean = false
)

object DepositCalculator {

    const val MIN_BALANCE_SAFE_WINDOW_DAYS = 3

    private val MC = MathContext(12, RoundingMode.HALF_UP)

    fun calculate(
        deposit: DepositEntity,
        today: CalendarDate = CalendarDate.today(),
        movements: List<SavingsMovementEntity> = emptyList()
    ): DepositCalculation {
        val productType = DepositProductType.fromKey(deposit.productType)
        return when (productType) {
            DepositProductType.DEPOSIT -> calculateFixedDeposit(deposit, today)
            DepositProductType.SAVINGS_DAILY,
            DepositProductType.SAVINGS_MIN_BALANCE -> calculateSavingsAccount(
                deposit = deposit,
                productType = productType,
                today = today,
                movements = movements
            )
        }
    }

    private fun calculateFixedDeposit(
        deposit: DepositEntity,
        today: CalendarDate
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
            productType = DepositProductType.DEPOSIT,
            startDate = start,
            endDate = end,
            totalDays = totalDays,
            elapsedDays = elapsedDays,
            daysRemaining = daysRemaining,
            progressFraction = progress,
            projectedProfitKopecks = profit,
            totalAtMaturityKopecks = deposit.principalKopecks + profit,
            payoutMode = payoutMode,
            isMatured = daysRemaining <= 0,
            effectiveRateBps = deposit.annualRateBps
        )
    }

    private fun calculateSavingsAccount(
        deposit: DepositEntity,
        productType: DepositProductType,
        today: CalendarDate,
        movements: List<SavingsMovementEntity>
    ): DepositCalculation {
        val openDate = CalendarDate.fromEpochDay(deposit.startEpochDay)
        val (periodStart, payoutDate, periodEndExclusive) = computeSavingsBillingPeriod(
            payoutDay = deposit.payoutDay,
            today = today
        )
        val effectiveStart = maxOf(periodStart, openDate)
        val totalPeriodDays = periodStart.daysUntil(periodEndExclusive).coerceAtLeast(1)
        val elapsedPeriodDays = periodStart.daysUntil(today).coerceIn(0, totalPeriodDays)
        val daysToPayout = today.daysUntil(payoutDate)
        val progress = (elapsedPeriodDays.toFloat() / totalPeriodDays.toFloat()).coerceIn(0f, 1f)

        val promoEndDate = deposit.promoEndEpochDay?.let { CalendarDate.fromEpochDay(it) }
        val promoActiveToday = deposit.promoRateBps != null &&
            promoEndDate != null &&
            today <= promoEndDate
        val effectiveRateToday = if (promoActiveToday) {
            deposit.promoRateBps!!
        } else {
            deposit.annualRateBps
        }
        val daysToPromoEnd = promoEndDate?.let { today.daysUntil(it) }
        val plannedEndDate = deposit.plannedEndEpochDay?.let { CalendarDate.fromEpochDay(it) }
        val daysToPlannedEnd = plannedEndDate?.let { today.daysUntil(it) }

        val safeWindowStart: CalendarDate?
        val safeWindowEnd: CalendarDate?
        val isInSafeWindow: Boolean
        if (productType == DepositProductType.SAVINGS_MIN_BALANCE) {
            val currentWindowStart = periodStart
            val currentWindowEnd = periodStart.plusDays(MIN_BALANCE_SAFE_WINDOW_DAYS)
            if (today in currentWindowStart..currentWindowEnd) {
                safeWindowStart = currentWindowStart
                safeWindowEnd = currentWindowEnd
                isInSafeWindow = true
            } else {
                safeWindowStart = periodEndExclusive
                safeWindowEnd = periodEndExclusive.plusDays(MIN_BALANCE_SAFE_WINDOW_DAYS)
                isInSafeWindow = false
            }
        } else {
            safeWindowStart = null
            safeWindowEnd = null
            isInSafeWindow = false
        }

        val sortedMovements = movements.sortedWith(
            compareByDescending<SavingsMovementEntity> { it.epochDay }.thenByDescending { it.id }
        )

        val accruedSoFar: Long
        val projectedPeriodProfit: Long
        val minBalanceInPeriod: Long?
        val nextPeriodProjected: Long?

        if (productType == DepositProductType.SAVINGS_DAILY) {
            var accruedDecimal = BigDecimal.ZERO
            var projectedDecimal = BigDecimal.ZERO
            var cursor = effectiveStart
            while (cursor < periodEndExclusive) {
                val bal = balanceAtEndOfDay(deposit.principalKopecks, movements, cursor)
                val rateBps = effectiveRateBpsOn(deposit, cursor)
                val dailyInt = dailyInterestDecimal(bal, rateBps, cursor.year)
                projectedDecimal = projectedDecimal.add(dailyInt, MC)
                if (cursor <= today) {
                    accruedDecimal = accruedDecimal.add(dailyInt, MC)
                }
                cursor = cursor.plusDays(1)
            }
            accruedSoFar = accruedDecimal.setScale(0, RoundingMode.HALF_UP).toLong()
            projectedPeriodProfit = projectedDecimal.setScale(0, RoundingMode.HALF_UP).toLong()
            minBalanceInPeriod = null
            nextPeriodProjected = null
        } else {
            // SAVINGS_MIN_BALANCE: interest for the entire billing period is earned ONLY on the
            // minimum balance observed during [effectiveStart .. periodEndExclusive).
            val minBal = computeMinBalanceInPeriod(
                currentBalanceKopecks = deposit.principalKopecks,
                movements = movements,
                fromInclusive = effectiveStart,
                toExclusive = periodEndExclusive,
                today = today
            )
            var accruedDecimal = BigDecimal.ZERO
            var projectedDecimal = BigDecimal.ZERO
            var cursor = effectiveStart
            while (cursor < periodEndExclusive) {
                val rateBps = effectiveRateBpsOn(deposit, cursor)
                val dailyInt = dailyInterestDecimal(minBal, rateBps, cursor.year)
                projectedDecimal = projectedDecimal.add(dailyInt, MC)
                if (cursor <= today) {
                    accruedDecimal = accruedDecimal.add(dailyInt, MC)
                }
                cursor = cursor.plusDays(1)
            }
            accruedSoFar = accruedDecimal.setScale(0, RoundingMode.HALF_UP).toLong()
            projectedPeriodProfit = projectedDecimal.setScale(0, RoundingMode.HALF_UP).toLong()
            minBalanceInPeriod = minBal

            // Compute next billing period projection using full current balance
            val (_, _, nextPeriodEndExcl) = computeNextBillingPeriod(
                payoutDay = deposit.payoutDay,
                currentPeriodEndExclusive = periodEndExclusive
            )
            var nextDecimal = BigDecimal.ZERO
            var nextCursor = periodEndExclusive
            while (nextCursor < nextPeriodEndExcl) {
                val rateBps = effectiveRateBpsOn(deposit, nextCursor)
                nextDecimal = nextDecimal.add(
                    dailyInterestDecimal(deposit.principalKopecks, rateBps, nextCursor.year),
                    MC
                )
                nextCursor = nextCursor.plusDays(1)
            }
            nextPeriodProjected = nextDecimal.setScale(0, RoundingMode.HALF_UP).toLong()
        }

        val effectivePayoutMode = if (deposit.capitalizationEnabled) {
            DepositPayoutMode.MONTHLY_CAPITALIZATION
        } else {
            DepositPayoutMode.MONTHLY_PAYOUT
        }

        return DepositCalculation(
            deposit = deposit,
            productType = productType,
            startDate = openDate,
            endDate = payoutDate,
            totalDays = totalPeriodDays,
            elapsedDays = elapsedPeriodDays,
            daysRemaining = daysToPayout,
            progressFraction = progress,
            projectedProfitKopecks = projectedPeriodProfit,
            totalAtMaturityKopecks = deposit.principalKopecks + projectedPeriodProfit,
            payoutMode = effectivePayoutMode,
            isMatured = false,
            effectiveRateBps = effectiveRateToday,
            isPromoActive = promoActiveToday,
            promoEndDate = promoEndDate,
            daysToPromoEnd = daysToPromoEnd,
            periodStartDate = periodStart,
            nextPayoutDate = payoutDate,
            daysToPayout = daysToPayout,
            accruedSoFarKopecks = accruedSoFar,
            minBalanceInPeriodKopecks = minBalanceInPeriod,
            nextPeriodProjectedProfitKopecks = nextPeriodProjected,
            movements = sortedMovements,
            plannedEndDate = plannedEndDate,
            daysToPlannedEnd = daysToPlannedEnd,
            safeWithdrawalWindowStart = safeWindowStart,
            safeWithdrawalWindowEnd = safeWindowEnd,
            isInSafeWithdrawalWindow = isInSafeWindow
        )
    }

    /**
     * Estimates how much interest (in kopecks) will be lost in the current billing period
     * if [withdrawalKopecks] is withdrawn on [onDate] from a SAVINGS_MIN_BALANCE account.
     */
    fun estimateMinBalanceWithdrawalImpact(
        deposit: DepositEntity,
        movements: List<SavingsMovementEntity>,
        withdrawalKopecks: Long,
        onDate: CalendarDate,
        today: CalendarDate = CalendarDate.today()
    ): WithdrawalImpact {
        val currentCalc = calculate(deposit, today, movements)
        val safeWithdrawal = withdrawalKopecks.coerceAtLeast(0L).coerceAtMost(deposit.principalKopecks)
        val simulatedDeposit = deposit.copy(
            principalKopecks = (deposit.principalKopecks - safeWithdrawal).coerceAtLeast(0L)
        )
        val simulatedMovement = SavingsMovementEntity(
            id = -1L,
            depositId = deposit.id,
            amountDeltaKopecks = -safeWithdrawal,
            epochDay = onDate.toEpochDay()
        )
        val simulatedCalc = calculate(simulatedDeposit, today, movements + simulatedMovement)
        val oldMin = currentCalc.minBalanceInPeriodKopecks ?: deposit.principalKopecks
        val newMin = simulatedCalc.minBalanceInPeriodKopecks ?: simulatedDeposit.principalKopecks
        val lostInterest = (currentCalc.projectedProfitKopecks - simulatedCalc.projectedProfitKopecks)
            .coerceAtLeast(0L)
        val (_, _, periodEndExclusive) = computeSavingsBillingPeriod(deposit.payoutDay, today)
        return WithdrawalImpact(
            oldMinBalanceKopecks = oldMin,
            newMinBalanceKopecks = newMin,
            lostInterestKopecks = lostInterest,
            safeWithdrawalDate = periodEndExclusive
        )
    }

    data class WithdrawalImpact(
        val oldMinBalanceKopecks: Long,
        val newMinBalanceKopecks: Long,
        val lostInterestKopecks: Long,
        val safeWithdrawalDate: CalendarDate
    )

    /**
     * Computes (periodStartInclusive, payoutDate, periodEndExclusive) for a savings account.
     * - payoutDay >= 31 ("Последний день месяца"): 1st of month .. last day of month (inclusive), payout on last day.
     * - payoutDay == 1 ("1-е число месяца"): 1st of current month .. 1st of next month (exclusive), payout on 1st of next month.
     * - payoutDay in 2..30: payoutDay of previous/current month .. next payoutDay.
     */
    fun computeSavingsBillingPeriod(
        payoutDay: Int,
        today: CalendarDate
    ): Triple<CalendarDate, CalendarDate, CalendarDate> {
        val safeDay = payoutDay.coerceIn(1, 31)
        if (safeDay >= 31) {
            val start = CalendarDate(today.year, today.month, 1)
            val lastDay = CalendarDate(today.year, today.month, CalendarDate.daysInMonth(today.year, today.month))
            return Triple(start, lastDay, lastDay.plusDays(1))
        }
        if (safeDay == 1) {
            val start = CalendarDate(today.year, today.month, 1)
            val nextMonthFirst = start.plusMonths(1)
            return Triple(start, nextMonthFirst, nextMonthFirst)
        }
        val thisMonthPayout = today.withDayOfMonthClamped(safeDay)
        return if (today < thisMonthPayout) {
            val prevPayout = today.plusMonths(-1).withDayOfMonthClamped(safeDay)
            Triple(prevPayout, thisMonthPayout, thisMonthPayout)
        } else {
            val nextPayout = today.plusMonths(1).withDayOfMonthClamped(safeDay)
            Triple(thisMonthPayout, nextPayout, nextPayout)
        }
    }

    private fun computeNextBillingPeriod(
        payoutDay: Int,
        currentPeriodEndExclusive: CalendarDate
    ): Triple<CalendarDate, CalendarDate, CalendarDate> {
        return computeSavingsBillingPeriod(payoutDay, currentPeriodEndExclusive)
    }

    fun effectiveRateBpsOn(deposit: DepositEntity, date: CalendarDate): Int {
        val promoRate = deposit.promoRateBps
        val promoEnd = deposit.promoEndEpochDay
        return if (promoRate != null && promoEnd != null && date.toEpochDay() <= promoEnd) {
            promoRate
        } else {
            deposit.annualRateBps
        }
    }

    fun balanceAtEndOfDay(
        currentBalanceKopecks: Long,
        movements: List<SavingsMovementEntity>,
        day: CalendarDate
    ): Long {
        val dayEpoch = day.toEpochDay()
        var futureDeltas = 0L
        for (m in movements) {
            if (m.epochDay > dayEpoch) {
                futureDeltas += m.amountDeltaKopecks
            }
        }
        return (currentBalanceKopecks - futureDeltas).coerceAtLeast(0L)
    }

    private fun computeMinBalanceInPeriod(
        currentBalanceKopecks: Long,
        movements: List<SavingsMovementEntity>,
        fromInclusive: CalendarDate,
        toExclusive: CalendarDate,
        today: CalendarDate
    ): Long {
        if (toExclusive <= fromInclusive) return currentBalanceKopecks.coerceAtLeast(0L)
        val lastTrackedDay = minOf(toExclusive.plusDays(-1), maxOf(today, fromInclusive))
        val movementsByDay = movements.groupBy { it.epochDay }
        var minBalance = Long.MAX_VALUE
        var cursor = fromInclusive
        while (cursor <= lastTrackedDay) {
            val endOfDayBal = balanceAtEndOfDay(currentBalanceKopecks, movements, cursor)
            if (endOfDayBal < minBalance) minBalance = endOfDayBal

            // Also check start-of-day balance and intraday dips when multiple movements happen on the same day
            val dayMovements = movementsByDay[cursor.toEpochDay()]
            if (!dayMovements.isNullOrEmpty()) {
                val totalDayDelta = dayMovements.sumOf { it.amountDeltaKopecks }
                var running = (endOfDayBal - totalDayDelta).coerceAtLeast(0L)
                if (running < minBalance) minBalance = running
                for (m in dayMovements.sortedBy { it.id }) {
                    running = (running + m.amountDeltaKopecks).coerceAtLeast(0L)
                    if (running < minBalance) minBalance = running
                }
            }
            cursor = cursor.plusDays(1)
        }
        // If there are already-recorded withdrawals scheduled later in the same period, reflect them too
        var futureCursor = lastTrackedDay.plusDays(1)
        while (futureCursor < toExclusive) {
            val bal = balanceAtEndOfDay(currentBalanceKopecks, movements, futureCursor)
            if (bal < minBalance) minBalance = bal
            futureCursor = futureCursor.plusDays(1)
        }
        return if (minBalance == Long.MAX_VALUE) currentBalanceKopecks.coerceAtLeast(0L) else minBalance
    }

    private fun dailyInterestDecimal(
        balanceKopecks: Long,
        annualRateBps: Int,
        year: Int
    ): BigDecimal {
        if (balanceKopecks <= 0L || annualRateBps <= 0) return BigDecimal.ZERO
        val yearBasis = CalendarDate.daysInYear(year)
        return BigDecimal(balanceKopecks)
            .multiply(BigDecimal(annualRateBps), MC)
            .divide(BigDecimal(10000L * yearBasis), MC)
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
