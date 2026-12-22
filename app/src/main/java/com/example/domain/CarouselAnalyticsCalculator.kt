package com.example.domain

import com.example.data.local.CreditCardEntity
import com.example.data.local.DepositEntity
import com.example.data.local.SavingsMovementEntity
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class WaterfallEventKind(val labelRu: String) {
    DEPOSIT_MATURITY("Закрытие вклада"),
    SAVINGS_PAYOUT("Выплата процентов"),
    CREDIT_MIN_PAYMENT("Мин. платёж"),
    CREDIT_GRACE_END("Погашение грейса")
}

data class LiquidityWaterfallStep(
    val id: String,
    val date: CalendarDate,
    val daysUntil: Int,
    val kind: WaterfallEventKind,
    val title: String,
    val bankName: String,
    val deltaKopecks: Long, // positive = inflow, negative = outflow
    val cumulativePoolWithoutDailyKopecks: Long,
    val projectedLiquidityBalanceKopecks: Long, // dailySavingsBalance + cumulativePoolWithoutDaily
    val isOverdue: Boolean = false,
    val creditCardId: Long? = null,
    val depositId: Long? = null
)

data class CashReleaseBucket(
    val year: Int,
    val month: Int,
    val labelRu: String,
    val inflowsKopecks: Long,
    val outflowsKopecks: Long,
    val netFreedKopecks: Long,
    val depositMaturityCount: Int
)

data class UpcomingFundRelease(
    val depositId: Long,
    val date: CalendarDate,
    val daysUntil: Int,
    val title: String,
    val bankName: String,
    val principalKopecks: Long,
    val profitKopecks: Long,
    val totalAmountKopecks: Long,
    val isSavingsPayout: Boolean
)

enum class CardCoverageStatus(val badgeRu: String) {
    NO_DEBT("Без долга"),
    COVERED_BY_DEPOSITS("Покрыто вкладом"),
    COVERED_WITH_DAILY("Покрыто с ежедн. %"),
    NEEDS_TOPUP("Нужен буфер")
}

data class CarouselAnalyticsSnapshot(
    val today: CalendarDate,
    val dailySavingsBalanceKopecks: Long,
    val minBalanceSavingsTotalKopecks: Long,
    val fixedDepositsTotalKopecks: Long,
    val totalWorkingCapitalKopecks: Long,
    val totalCreditLimitKopecks: Long,
    val totalCreditDebtKopecks: Long,
    val netCarouselPositionKopecks: Long,
    val requiredDailyLiquidityKopecks: Long,
    val liquidityDeltaKopecks: Long, // dailySavingsBalance - requiredDailyLiquidity (>0 surplus, <0 deficit)
    val peakDeficitDate: CalendarDate?,
    val peakDeficitReason: String?,
    val calendarMonthProfitKopecks: Long,
    val averageMonthlyProfitKopecks: Long,
    val weightedAverageRateBps: Int,
    val creditUtilizationPercent: Int,
    val debtCoveragePercent: Int,
    val waterfallSteps: List<LiquidityWaterfallStep>,
    val releaseBuckets: List<CashReleaseBucket>,
    val upcomingReleases: List<UpcomingFundRelease>,
    val cardCoverage: Map<Long, CardCoverageStatus>,
    val activeFixedDepositCount: Int,
    val activeDailySavingsCount: Int,
    val activeMinBalanceSavingsCount: Int
) {
    val hasDeficit: Boolean get() = liquidityDeltaKopecks < 0L
    val deficitAmountKopecks: Long get() = (-liquidityDeltaKopecks).coerceAtLeast(0L)
    val surplusAmountKopecks: Long get() = liquidityDeltaKopecks.coerceAtLeast(0L)
    val hasAnyCarouselData: Boolean
        get() = totalWorkingCapitalKopecks > 0L || totalCreditDebtKopecks > 0L || totalCreditLimitKopecks > 0L
}

object CarouselAnalyticsCalculator {

    private val MC = MathContext(12, RoundingMode.HALF_UP)
    private const val AVG_DAYS_PER_MONTH = 30.4375

    private data class RawCashFlow(
        val id: String,
        val rawDate: CalendarDate,
        val effectiveDate: CalendarDate,
        val kind: WaterfallEventKind,
        val title: String,
        val bankName: String,
        val deltaKopecks: Long,
        val isOverdue: Boolean = false,
        val creditCardId: Long? = null,
        val depositId: Long? = null
    )

    fun calculate(
        cards: List<CreditCardEntity>,
        deposits: List<DepositEntity>,
        movementsByDepositId: Map<Long, List<SavingsMovementEntity>> = emptyMap(),
        today: CalendarDate = CalendarDate.today()
    ): CarouselAnalyticsSnapshot {
        val activeDeposits = deposits.filter { !it.isClosed }
        val depositCalcs = activeDeposits.map { dep ->
            DepositCalculator.calculate(dep, today, movementsByDepositId[dep.id].orEmpty())
        }

        var dailySavingsBalance = 0L
        var minBalanceSavingsTotal = 0L
        var fixedDepositsTotal = 0L
        var activeFixedCount = 0
        var activeDailyCount = 0
        var activeMinBalCount = 0

        for (calc in depositCalcs) {
            val bal = calc.deposit.principalKopecks.coerceAtLeast(0L)
            when (calc.productType) {
                DepositProductType.DEPOSIT -> {
                    fixedDepositsTotal += bal
                    activeFixedCount++
                }
                DepositProductType.SAVINGS_DAILY -> {
                    dailySavingsBalance += bal
                    activeDailyCount++
                }
                DepositProductType.SAVINGS_MIN_BALANCE -> {
                    minBalanceSavingsTotal += bal
                    activeMinBalCount++
                }
            }
        }

        val totalWorkingCapital = fixedDepositsTotal + dailySavingsBalance + minBalanceSavingsTotal
        val totalCreditLimit = cards.sumOf { it.creditLimitKopecks.coerceAtLeast(0L) }
        val totalCreditDebt = cards.sumOf { it.currentDebtKopecks.coerceAtLeast(0L) }
        val netPosition = totalWorkingCapital - totalCreditDebt

        val creditUtilizationPercent = if (totalCreditLimit > 0L) {
            ((totalCreditDebt.toDouble() * 100.0) / totalCreditLimit.toDouble()).roundToInt().coerceIn(0, 100)
        } else {
            0
        }
        val debtCoveragePercent = if (totalCreditDebt > 0L) {
            ((totalWorkingCapital.toDouble() * 100.0) / totalCreditDebt.toDouble()).roundToInt().coerceAtLeast(0)
        } else {
            100
        }

        // Weighted average annual rate across active working capital
        val weightedRateBps = if (totalWorkingCapital > 0L) {
            val weightedSum = depositCalcs.fold(BigDecimal.ZERO) { acc, calc ->
                val bal = calc.deposit.principalKopecks.coerceAtLeast(0L)
                acc.add(BigDecimal(bal).multiply(BigDecimal(calc.effectiveRateBps), MC), MC)
            }
            weightedSum.divide(BigDecimal(totalWorkingCapital), 0, RoundingMode.HALF_UP).toInt()
        } else {
            0
        }

        // Expected profit for current calendar month & average monthly profit
        val calendarMonthProfit = computeCalendarMonthProfit(
            depositCalcs = depositCalcs,
            movementsByDepositId = movementsByDepositId,
            today = today
        )
        val averageMonthlyProfit = computeAverageMonthlyProfit(depositCalcs)

        // Build chronological cash-flow waterfall
        val rawFlows = mutableListOf<RawCashFlow>()
        val upcomingReleases = mutableListOf<UpcomingFundRelease>()

        // 1. Inflows from active fixed-term deposits & savings payouts
        for (calc in depositCalcs) {
            val dep = calc.deposit
            when (calc.productType) {
                DepositProductType.DEPOSIT -> {
                    val endDate = calc.endDate
                    // Include already-matured (within 30 days) as immediately available today, and future maturities
                    if (endDate >= today.plusDays(-30)) {
                        val effectiveDate = if (endDate < today) today else endDate
                        val totalRelease = dep.principalKopecks + calc.projectedProfitKopecks
                        rawFlows.add(
                            RawCashFlow(
                                id = "wf_dep_${dep.id}_${endDate.toEpochDay()}",
                                rawDate = endDate,
                                effectiveDate = effectiveDate,
                                kind = WaterfallEventKind.DEPOSIT_MATURITY,
                                title = dep.title,
                                bankName = dep.bankName,
                                deltaKopecks = totalRelease,
                                isOverdue = false,
                                depositId = dep.id
                            )
                        )
                        upcomingReleases.add(
                            UpcomingFundRelease(
                                depositId = dep.id,
                                date = endDate,
                                daysUntil = today.daysUntil(endDate),
                                title = dep.title,
                                bankName = dep.bankName,
                                principalKopecks = dep.principalKopecks,
                                profitKopecks = calc.projectedProfitKopecks,
                                totalAmountKopecks = totalRelease,
                                isSavingsPayout = false
                            )
                        )
                    }
                }
                DepositProductType.SAVINGS_DAILY,
                DepositProductType.SAVINGS_MIN_BALANCE -> {
                    val payoutDate = calc.nextPayoutDate
                    if (payoutDate != null && payoutDate >= today && calc.projectedProfitKopecks > 0L) {
                        // Daily-% interest is always immediately liquid; min-balance interest is liquid if paid out
                        if (calc.productType == DepositProductType.SAVINGS_DAILY || !dep.capitalizationEnabled) {
                            rawFlows.add(
                                RawCashFlow(
                                    id = "wf_sav_${dep.id}_${payoutDate.toEpochDay()}",
                                    rawDate = payoutDate,
                                    effectiveDate = payoutDate,
                                    kind = WaterfallEventKind.SAVINGS_PAYOUT,
                                    title = dep.title,
                                    bankName = dep.bankName,
                                    deltaKopecks = calc.projectedProfitKopecks,
                                    depositId = dep.id
                                )
                            )
                        }
                        upcomingReleases.add(
                            UpcomingFundRelease(
                                depositId = dep.id,
                                date = payoutDate,
                                daysUntil = today.daysUntil(payoutDate),
                                title = dep.title,
                                bankName = dep.bankName,
                                principalKopecks = 0L,
                                profitKopecks = calc.projectedProfitKopecks,
                                totalAmountKopecks = calc.projectedProfitKopecks,
                                isSavingsPayout = true
                            )
                        )
                    }
                }
            }
        }

        // 2. Outflows from credit cards (avoiding double counting min payments against full grace-end debt)
        val cardCoverage = mutableMapOf<Long, CardCoverageStatus>()
        for (card in cards) {
            if (card.currentDebtKopecks <= 0L) {
                cardCoverage[card.id] = CardCoverageStatus.NO_DEBT
                continue
            }
            val status = GracePeriodCalculator.calculateCardStatus(card, today)
            val graceEnd = status.graceEndDate ?: continue
            val upcomingMins = GracePeriodCalculator.upcomingMinPaymentDates(card, today)
                .filter { it < graceEnd }

            var remainingDebt = card.currentDebtKopecks
            for (minDate in upcomingMins) {
                if (remainingDebt <= 0L) break
                val minPay = status.minPaymentAmountKopecks.coerceAtMost(remainingDebt)
                val isOverdue = minDate < today
                rawFlows.add(
                    RawCashFlow(
                        id = "wf_min_${card.id}_${minDate.toEpochDay()}",
                        rawDate = minDate,
                        effectiveDate = if (isOverdue) today else minDate,
                        kind = WaterfallEventKind.CREDIT_MIN_PAYMENT,
                        title = card.cardName,
                        bankName = card.bankName,
                        deltaKopecks = -minPay,
                        isOverdue = isOverdue,
                        creditCardId = card.id
                    )
                )
                remainingDebt -= minPay
            }

            if (remainingDebt > 0L) {
                val isOverdue = graceEnd < today
                rawFlows.add(
                    RawCashFlow(
                        id = "wf_grace_${card.id}_${graceEnd.toEpochDay()}",
                        rawDate = graceEnd,
                        effectiveDate = if (isOverdue) today else graceEnd,
                        kind = WaterfallEventKind.CREDIT_GRACE_END,
                        title = card.cardName,
                        bankName = card.bankName,
                        deltaKopecks = -remainingDebt,
                        isOverdue = isOverdue,
                        creditCardId = card.id
                    )
                )
            }
        }

        // Sort chronologically: on the same date, inflows arrive before outflows
        val sortedFlows = rawFlows.sortedWith(
            compareBy<RawCashFlow> { it.effectiveDate }
                .thenBy { if (it.deltaKopecks >= 0L) 0 else 1 }
                .thenBy { it.kind.ordinal }
                .thenBy { it.id }
        )

        var runningPool = 0L
        var minRunningPool = 0L
        var peakDeficitDate: CalendarDate? = null
        var peakDeficitReason: String? = null
        val waterfallSteps = mutableListOf<LiquidityWaterfallStep>()

        // Also evaluate per-card coverage as we walk the waterfall
        for (flow in sortedFlows) {
            runningPool += flow.deltaKopecks
            if (runningPool < minRunningPool) {
                minRunningPool = runningPool
                peakDeficitDate = flow.rawDate
                peakDeficitReason = "${flow.kind.labelRu}: ${flow.bankName} • ${flow.title}"
            }
            val projectedWithDaily = dailySavingsBalance + runningPool
            waterfallSteps.add(
                LiquidityWaterfallStep(
                    id = flow.id,
                    date = flow.rawDate,
                    daysUntil = today.daysUntil(flow.rawDate),
                    kind = flow.kind,
                    title = flow.title,
                    bankName = flow.bankName,
                    deltaKopecks = flow.deltaKopecks,
                    cumulativePoolWithoutDailyKopecks = runningPool,
                    projectedLiquidityBalanceKopecks = projectedWithDaily,
                    isOverdue = flow.isOverdue,
                    creditCardId = flow.creditCardId,
                    depositId = flow.depositId
                )
            )
            if (flow.creditCardId != null && flow.kind == WaterfallEventKind.CREDIT_GRACE_END) {
                cardCoverage[flow.creditCardId] = when {
                    runningPool >= 0L -> CardCoverageStatus.COVERED_BY_DEPOSITS
                    projectedWithDaily >= 0L -> CardCoverageStatus.COVERED_WITH_DAILY
                    else -> CardCoverageStatus.NEEDS_TOPUP
                }
            }
        }

        val requiredDailyLiquidity = (-minRunningPool).coerceAtLeast(0L)
        val liquidityDelta = dailySavingsBalance - requiredDailyLiquidity

        // Build monthly release buckets ("Когда освободятся деньги")
        val releaseBuckets = buildReleaseBuckets(sortedFlows, today)

        return CarouselAnalyticsSnapshot(
            today = today,
            dailySavingsBalanceKopecks = dailySavingsBalance,
            minBalanceSavingsTotalKopecks = minBalanceSavingsTotal,
            fixedDepositsTotalKopecks = fixedDepositsTotal,
            totalWorkingCapitalKopecks = totalWorkingCapital,
            totalCreditLimitKopecks = totalCreditLimit,
            totalCreditDebtKopecks = totalCreditDebt,
            netCarouselPositionKopecks = netPosition,
            requiredDailyLiquidityKopecks = requiredDailyLiquidity,
            liquidityDeltaKopecks = liquidityDelta,
            peakDeficitDate = peakDeficitDate,
            peakDeficitReason = peakDeficitReason,
            calendarMonthProfitKopecks = calendarMonthProfit,
            averageMonthlyProfitKopecks = averageMonthlyProfit,
            weightedAverageRateBps = weightedRateBps,
            creditUtilizationPercent = creditUtilizationPercent,
            debtCoveragePercent = debtCoveragePercent,
            waterfallSteps = waterfallSteps,
            releaseBuckets = releaseBuckets,
            upcomingReleases = upcomingReleases.sortedWith(
                compareBy<UpcomingFundRelease> { it.date }.thenBy { it.isSavingsPayout }
            ),
            cardCoverage = cardCoverage,
            activeFixedDepositCount = activeFixedCount,
            activeDailySavingsCount = activeDailyCount,
            activeMinBalanceSavingsCount = activeMinBalCount
        )
    }

    private fun computeCalendarMonthProfit(
        depositCalcs: List<DepositCalculation>,
        movementsByDepositId: Map<Long, List<SavingsMovementEntity>>,
        today: CalendarDate
    ): Long {
        val monthStart = CalendarDate(today.year, today.month, 1)
        val nextMonthStart = monthStart.plusMonths(1)
        var totalDecimal = BigDecimal.ZERO

        for (calc in depositCalcs) {
            val dep = calc.deposit
            when (calc.productType) {
                DepositProductType.DEPOSIT -> {
                    // Overlap of [startDate, endDate) with [monthStart, nextMonthStart)
                    val overlapStart = maxOf(calc.startDate, monthStart)
                    val overlapEnd = minOf(calc.endDate, nextMonthStart)
                    if (overlapEnd > overlapStart && calc.totalDays > 0) {
                        val overlapDays = overlapStart.daysUntil(overlapEnd)
                        val monthShare = BigDecimal(calc.projectedProfitKopecks)
                            .multiply(BigDecimal(overlapDays), MC)
                            .divide(BigDecimal(calc.totalDays), MC)
                        totalDecimal = totalDecimal.add(monthShare, MC)
                    }
                }
                DepositProductType.SAVINGS_DAILY -> {
                    val movements = movementsByDepositId[dep.id].orEmpty()
                    val effectiveStart = maxOf(calc.startDate, monthStart)
                    var cursor = effectiveStart
                    while (cursor < nextMonthStart) {
                        val bal = DepositCalculator.balanceAtEndOfDay(dep.principalKopecks, movements, cursor)
                        val rateBps = DepositCalculator.effectiveRateBpsOn(dep, cursor)
                        totalDecimal = totalDecimal.add(dailyInterestDecimal(bal, rateBps, cursor.year), MC)
                        cursor = cursor.plusDays(1)
                    }
                }
                DepositProductType.SAVINGS_MIN_BALANCE -> {
                    val (_, _, currentPeriodEndExcl) = DepositCalculator.computeSavingsBillingPeriod(dep.payoutDay, today)
                    val minBalInCurrentPeriod = calc.minBalanceInPeriodKopecks ?: dep.principalKopecks
                    val effectiveStart = maxOf(calc.startDate, monthStart)
                    var cursor = effectiveStart
                    while (cursor < nextMonthStart) {
                        val baseBal = if (cursor < currentPeriodEndExcl) {
                            minBalInCurrentPeriod
                        } else {
                            dep.principalKopecks
                        }
                        val rateBps = DepositCalculator.effectiveRateBpsOn(dep, cursor)
                        totalDecimal = totalDecimal.add(dailyInterestDecimal(baseBal, rateBps, cursor.year), MC)
                        cursor = cursor.plusDays(1)
                    }
                }
            }
        }

        return totalDecimal.setScale(0, RoundingMode.HALF_UP).toLong()
    }

    private fun computeAverageMonthlyProfit(depositCalcs: List<DepositCalculation>): Long {
        var total = 0.0
        for (calc in depositCalcs) {
            val dep = calc.deposit
            when (calc.productType) {
                DepositProductType.DEPOSIT -> {
                    val days = calc.totalDays.coerceAtLeast(1)
                    total += (calc.projectedProfitKopecks.toDouble() / days.toDouble()) * AVG_DAYS_PER_MONTH
                }
                DepositProductType.SAVINGS_DAILY,
                DepositProductType.SAVINGS_MIN_BALANCE -> {
                    val principal = dep.principalKopecks.coerceAtLeast(0L).toDouble()
                    val rateFraction = calc.effectiveRateBps.toDouble() / 10000.0
                    total += (principal * rateFraction) / 12.0
                }
            }
        }
        return total.roundToLong()
    }

    private fun buildReleaseBuckets(
        sortedFlows: List<RawCashFlow>,
        today: CalendarDate
    ): List<CashReleaseBucket> {
        if (sortedFlows.isEmpty()) return emptyList()
        val grouped = sortedFlows.groupBy { it.effectiveDate.year to it.effectiveDate.month }
        return grouped.entries
            .sortedWith(compareBy({ it.key.first }, { it.key.second }))
            .take(6)
            .map { (ym, flows) ->
                val (year, month) = ym
                val inflows = flows.filter { it.deltaKopecks > 0L }.sumOf { it.deltaKopecks }
                val outflows = flows.filter { it.deltaKopecks < 0L }.sumOf { -it.deltaKopecks }
                val maturities = flows.count { it.kind == WaterfallEventKind.DEPOSIT_MATURITY }
                val monthDate = CalendarDate(year, month, 1)
                val label = if (year == today.year) {
                    monthDate.formatMonthYearRu().substringBefore(" ")
                } else {
                    monthDate.formatMonthYearRu()
                }
                CashReleaseBucket(
                    year = year,
                    month = month,
                    labelRu = label,
                    inflowsKopecks = inflows,
                    outflowsKopecks = outflows,
                    netFreedKopecks = inflows - outflows,
                    depositMaturityCount = maturities
                )
            }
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
}
