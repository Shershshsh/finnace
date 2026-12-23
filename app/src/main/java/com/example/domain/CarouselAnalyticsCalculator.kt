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
    MIN_BALANCE_RELEASE("Окно снятия (мин. ост.)"),
    SAVINGS_PLANNED_END("План. закрытие счёта"),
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
    val projectedLiquidityBalanceKopecks: Long, // startingLiquidLiquidity + cumulativePoolWithoutDaily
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

data class ProtectedSavingsAccount(
    val depositId: Long,
    val title: String,
    val bankName: String,
    val productType: DepositProductType,
    val balanceKopecks: Long,
    val rateBps: Int,
    val baselineRateBps: Int?,
    val isAutoProtected: Boolean,
    val isManualProtected: Boolean
)

data class PortfolioBucketSummary(
    val productType: DepositProductType,
    val labelRu: String,
    val count: Int,
    val amountKopecks: Long,
    val sharePercent: Int,
    val weightedRateBps: Int
)

enum class CardCoverageStatus(val badgeRu: String) {
    NO_DEBT("Без долга"),
    COVERED_BY_DEPOSITS("Покрыто вкладом"),
    COVERED_WITH_DAILY("Покрыто с ежедн. %"),
    NEEDS_TOPUP("Нужен буфер")
}

data class CarouselAnalyticsSnapshot(
    val today: CalendarDate,
    /** Spendable daily-% buffer (excludes auto high-rate and manually excluded accounts). */
    val dailySavingsBalanceKopecks: Long,
    /** Total principal across ALL active SAVINGS_DAILY accounts (including protected). */
    val dailySavingsTotalKopecks: Long,
    /** Principal of SAVINGS_DAILY accounts protected from the spendable liquidity buffer. */
    val protectedDailySavingsTotalKopecks: Long,
    /** Principal of SAVINGS_MIN_BALANCE accounts manually excluded from liquidity buffer. */
    val protectedMinBalanceTotalKopecks: Long,
    /** Non-protected SAVINGS_MIN_BALANCE principal currently inside its 3-day safe withdrawal window. */
    val availableNowMinBalanceKopecks: Long,
    /** Immediate spendable liquidity today = liquidDailySavings + availableNowMinBalance. */
    val startingLiquidLiquidityKopecks: Long,
    val minBalanceSavingsTotalKopecks: Long,
    val fixedDepositsTotalKopecks: Long,
    val totalWorkingCapitalKopecks: Long,
    /** Strictly capped working capital participating in the carousel: min(totalWorkingCapital, totalCreditDebt). */
    val carouselCapitalKopecks: Long,
    /** Personal funds placed above total credit card debt: (totalWorkingCapital - totalCreditDebt).coerceAtLeast(0). */
    val ownCapitalKopecks: Long,
    val totalCreditLimitKopecks: Long,
    val totalCreditDebtKopecks: Long,
    /** Net carousel position: carouselCapital - totalCreditDebt (<= 0). */
    val netCarouselPositionKopecks: Long,
    /** Total portfolio net position: totalWorkingCapital - totalCreditDebt (includes personal funds). */
    val totalPortfolioNetKopecks: Long,
    val requiredDailyLiquidityKopecks: Long,
    val liquidityDeltaKopecks: Long, // startingLiquidLiquidity - requiredDailyLiquidity (>0 surplus, <0 deficit)
    val peakDeficitDate: CalendarDate?,
    val peakDeficitReason: String?,
    /** Strictly carousel profit for the current calendar month: carouselCapital × weightedAvgRate (prorated). */
    val calendarMonthProfitKopecks: Long,
    /** Strictly carousel average monthly profit: carouselCapital × weightedAvgRate / 12. */
    val averageMonthlyProfitKopecks: Long,
    /** Full portfolio profit across ALL deposits & savings (reference only, includes personal funds). */
    val totalPortfolioMonthProfitKopecks: Long,
    val totalPortfolioAvgMonthProfitKopecks: Long,
    val weightedAverageRateBps: Int,
    val creditUtilizationPercent: Int,
    /** Strictly 0..100% when debt > 0; 0% when there is no debt. */
    val debtCoveragePercent: Int,
    val waterfallSteps: List<LiquidityWaterfallStep>,
    val releaseBuckets: List<CashReleaseBucket>,
    val upcomingReleases: List<UpcomingFundRelease>,
    val cardCoverage: Map<Long, CardCoverageStatus>,
    val protectedAccounts: List<ProtectedSavingsAccount>,
    val bucketSummaries: List<PortfolioBucketSummary>,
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

    const val HIGH_RATE_PROTECTION_THRESHOLD_BPS = 500 // +5.00 п.п. above weighted avg of other active placements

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

        // Determine protected savings accounts (high-rate auto-protection for SAVINGS_DAILY + manual override)
        val protectedByDepositId = mutableMapOf<Long, ProtectedSavingsAccount>()
        for (calc in depositCalcs) {
            val dep = calc.deposit
            val bal = dep.principalKopecks.coerceAtLeast(0L)
            if (!calc.productType.isSavings) continue

            val isManual = dep.excludeFromLiquidityBuffer
            val otherBaseline = if (calc.productType == DepositProductType.SAVINGS_DAILY) {
                weightedAverageRateBpsExcluding(depositCalcs, dep.id)
            } else {
                null
            }
            val isAuto = calc.productType == DepositProductType.SAVINGS_DAILY &&
                bal > 0L &&
                otherBaseline != null &&
                (calc.effectiveRateBps - otherBaseline) >= HIGH_RATE_PROTECTION_THRESHOLD_BPS

            if (isAuto || isManual) {
                protectedByDepositId[dep.id] = ProtectedSavingsAccount(
                    depositId = dep.id,
                    title = dep.title,
                    bankName = dep.bankName,
                    productType = calc.productType,
                    balanceKopecks = bal,
                    rateBps = calc.effectiveRateBps,
                    baselineRateBps = otherBaseline,
                    isAutoProtected = isAuto,
                    isManualProtected = isManual
                )
            }
        }

        var dailySavingsTotal = 0L
        var liquidDailySavings = 0L
        var protectedDailySavingsTotal = 0L
        var minBalanceSavingsTotal = 0L
        var protectedMinBalanceTotal = 0L
        var availableNowMinBalance = 0L
        var fixedDepositsTotal = 0L
        var activeFixedCount = 0
        var activeDailyCount = 0
        var activeMinBalCount = 0

        val fixedCalcs = mutableListOf<DepositCalculation>()
        val dailyCalcs = mutableListOf<DepositCalculation>()
        val minBalCalcs = mutableListOf<DepositCalculation>()

        for (calc in depositCalcs) {
            val bal = calc.deposit.principalKopecks.coerceAtLeast(0L)
            val isProtected = protectedByDepositId.containsKey(calc.deposit.id)
            when (calc.productType) {
                DepositProductType.DEPOSIT -> {
                    fixedDepositsTotal += bal
                    activeFixedCount++
                    fixedCalcs.add(calc)
                }
                DepositProductType.SAVINGS_DAILY -> {
                    dailySavingsTotal += bal
                    if (isProtected) {
                        protectedDailySavingsTotal += bal
                    } else {
                        liquidDailySavings += bal
                    }
                    activeDailyCount++
                    dailyCalcs.add(calc)
                }
                DepositProductType.SAVINGS_MIN_BALANCE -> {
                    minBalanceSavingsTotal += bal
                    if (isProtected) {
                        protectedMinBalanceTotal += bal
                    } else if (calc.isInSafeWithdrawalWindow) {
                        availableNowMinBalance += bal
                    }
                    activeMinBalCount++
                    minBalCalcs.add(calc)
                }
            }
        }

        val totalWorkingCapital = fixedDepositsTotal + dailySavingsTotal + minBalanceSavingsTotal
        val startingLiquidLiquidity = liquidDailySavings + availableNowMinBalance
        val totalCreditLimit = cards.sumOf { it.creditLimitKopecks.coerceAtLeast(0L) }
        val totalCreditDebt = cards.sumOf { it.currentDebtKopecks.coerceAtLeast(0L) }

        // Strictly cap carousel capital at used credit debt (personal money is separate!)
        val carouselCapital = minOf(totalWorkingCapital, totalCreditDebt)
        val ownCapital = (totalWorkingCapital - totalCreditDebt).coerceAtLeast(0L)
        val netCarouselPosition = carouselCapital - totalCreditDebt
        val totalPortfolioNet = totalWorkingCapital - totalCreditDebt

        val creditUtilizationPercent = if (totalCreditLimit > 0L) {
            ((totalCreditDebt.toDouble() * 100.0) / totalCreditLimit.toDouble()).roundToInt().coerceIn(0, 100)
        } else {
            0
        }
        val debtCoveragePercent = if (totalCreditDebt > 0L) {
            ((carouselCapital.toDouble() * 100.0) / totalCreditDebt.toDouble()).roundToInt().coerceIn(0, 100)
        } else {
            0
        }

        // Weighted average annual rate across ALL active working capital
        val weightedRateBps = computeWeightedRateBps(depositCalcs)

        // Bucket summaries with exact shares & weighted average rate per category
        val bucketSummaries = buildBucketSummaries(
            totalWorkingCapital = totalWorkingCapital,
            fixedCalcs = fixedCalcs,
            dailyCalcs = dailyCalcs,
            minBalCalcs = minBalCalcs
        )

        // Full portfolio profit (reference only — includes personal funds)
        val totalPortfolioMonthProfit = computePortfolioMonthProfit(
            depositCalcs = depositCalcs,
            movementsByDepositId = movementsByDepositId,
            today = today
        )
        val totalPortfolioAvgMonthProfit = computePortfolioAverageMonthlyProfit(depositCalcs)

        // STRICT carousel profit: carouselCapital × weightedAverageRate
        val daysInMonth = CalendarDate.daysInMonth(today.year, today.month)
        val daysInYear = CalendarDate.daysInYear(today.year)
        val calendarMonthProfit = if (carouselCapital > 0L && weightedRateBps > 0) {
            BigDecimal(carouselCapital)
                .multiply(BigDecimal(weightedRateBps), MC)
                .multiply(BigDecimal(daysInMonth), MC)
                .divide(BigDecimal(10000L * daysInYear), 0, RoundingMode.HALF_UP)
                .toLong()
        } else {
            0L
        }
        val averageMonthlyProfit = if (carouselCapital > 0L && weightedRateBps > 0) {
            BigDecimal(carouselCapital)
                .multiply(BigDecimal(weightedRateBps), MC)
                .divide(BigDecimal(10000L * 12L), 0, RoundingMode.HALF_UP)
                .toLong()
        } else {
            0L
        }

        // Build chronological cash-flow waterfall (NO double-counting!)
        val rawFlows = mutableListOf<RawCashFlow>()
        val upcomingReleases = mutableListOf<UpcomingFundRelease>()

        for (calc in depositCalcs) {
            val dep = calc.deposit
            val isProtected = protectedByDepositId.containsKey(dep.id)
            val plannedEnd = calc.plannedEndDate
            when (calc.productType) {
                DepositProductType.DEPOSIT -> {
                    val endDate = calc.endDate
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
                DepositProductType.SAVINGS_DAILY -> {
                    val payoutDate = calc.nextPayoutDate
                    val payoutWithinPlannedEnd = plannedEnd == null || (payoutDate != null && payoutDate <= plannedEnd)
                    if (payoutDate != null && payoutDate >= today && payoutWithinPlannedEnd && calc.projectedProfitKopecks > 0L) {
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
                    // Only release principal on plannedEndDate if account is PROTECTED (excluded from starting liquidity)
                    // Non-protected daily-% principal is already inside liquidDailySavings from day 0.
                    if (isProtected && plannedEnd != null && plannedEnd >= today && dep.principalKopecks > 0L) {
                        rawFlows.add(
                            RawCashFlow(
                                id = "wf_sav_end_${dep.id}_${plannedEnd.toEpochDay()}",
                                rawDate = plannedEnd,
                                effectiveDate = plannedEnd,
                                kind = WaterfallEventKind.SAVINGS_PLANNED_END,
                                title = dep.title,
                                bankName = dep.bankName,
                                deltaKopecks = dep.principalKopecks,
                                depositId = dep.id
                            )
                        )
                        upcomingReleases.add(
                            UpcomingFundRelease(
                                depositId = dep.id,
                                date = plannedEnd,
                                daysUntil = today.daysUntil(plannedEnd),
                                title = dep.title,
                                bankName = dep.bankName,
                                principalKopecks = dep.principalKopecks,
                                profitKopecks = 0L,
                                totalAmountKopecks = dep.principalKopecks,
                                isSavingsPayout = false
                            )
                        )
                    }
                }
                DepositProductType.SAVINGS_MIN_BALANCE -> {
                    val payoutDate = calc.nextPayoutDate
                    val (_, _, nextResetDate) = DepositCalculator.computeSavingsBillingPeriod(dep.payoutDay, today)
                    val payoutWithinPlannedEnd = plannedEnd == null || (payoutDate != null && payoutDate <= plannedEnd)

                    if (payoutDate != null && payoutDate >= today && payoutWithinPlannedEnd && calc.projectedProfitKopecks > 0L) {
                        if (!dep.capitalizationEnabled) {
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

                    // Release principal ONCE (zero double-counting between safe window, next reset, and plannedEndDate)
                    if (dep.principalKopecks > 0L) {
                        when {
                            isProtected -> {
                                if (plannedEnd != null && plannedEnd >= today) {
                                    rawFlows.add(
                                        RawCashFlow(
                                            id = "wf_sav_end_${dep.id}_${plannedEnd.toEpochDay()}",
                                            rawDate = plannedEnd,
                                            effectiveDate = plannedEnd,
                                            kind = WaterfallEventKind.SAVINGS_PLANNED_END,
                                            title = dep.title,
                                            bankName = dep.bankName,
                                            deltaKopecks = dep.principalKopecks,
                                            depositId = dep.id
                                        )
                                    )
                                    upcomingReleases.add(
                                        UpcomingFundRelease(
                                            depositId = dep.id,
                                            date = plannedEnd,
                                            daysUntil = today.daysUntil(plannedEnd),
                                            title = dep.title,
                                            bankName = dep.bankName,
                                            principalKopecks = dep.principalKopecks,
                                            profitKopecks = 0L,
                                            totalAmountKopecks = dep.principalKopecks,
                                            isSavingsPayout = false
                                        )
                                    )
                                }
                            }
                            calc.isInSafeWithdrawalWindow -> {
                                // Already included in startingLiquidLiquidity via availableNowMinBalance!
                                // Do not add a second principal inflow on nextResetDate or plannedEndDate.
                            }
                            plannedEnd != null && plannedEnd >= today && plannedEnd < nextResetDate -> {
                                rawFlows.add(
                                    RawCashFlow(
                                        id = "wf_sav_end_${dep.id}_${plannedEnd.toEpochDay()}",
                                        rawDate = plannedEnd,
                                        effectiveDate = plannedEnd,
                                        kind = WaterfallEventKind.SAVINGS_PLANNED_END,
                                        title = dep.title,
                                        bankName = dep.bankName,
                                        deltaKopecks = dep.principalKopecks,
                                        depositId = dep.id
                                    )
                                )
                                upcomingReleases.add(
                                    UpcomingFundRelease(
                                        depositId = dep.id,
                                        date = plannedEnd,
                                        daysUntil = today.daysUntil(plannedEnd),
                                        title = dep.title,
                                        bankName = dep.bankName,
                                        principalKopecks = dep.principalKopecks,
                                        profitKopecks = 0L,
                                        totalAmountKopecks = dep.principalKopecks,
                                        isSavingsPayout = false
                                    )
                                )
                            }
                            else -> {
                                rawFlows.add(
                                    RawCashFlow(
                                        id = "wf_min_rel_${dep.id}_${nextResetDate.toEpochDay()}",
                                        rawDate = nextResetDate,
                                        effectiveDate = nextResetDate,
                                        kind = WaterfallEventKind.MIN_BALANCE_RELEASE,
                                        title = dep.title,
                                        bankName = dep.bankName,
                                        deltaKopecks = dep.principalKopecks,
                                        depositId = dep.id
                                    )
                                )
                                upcomingReleases.add(
                                    UpcomingFundRelease(
                                        depositId = dep.id,
                                        date = nextResetDate,
                                        daysUntil = today.daysUntil(nextResetDate),
                                        title = dep.title,
                                        bankName = dep.bankName,
                                        principalKopecks = dep.principalKopecks,
                                        profitKopecks = 0L,
                                        totalAmountKopecks = dep.principalKopecks,
                                        isSavingsPayout = false
                                    )
                                )
                            }
                        }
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

        for (flow in sortedFlows) {
            runningPool += flow.deltaKopecks
            if (runningPool < minRunningPool) {
                minRunningPool = runningPool
                peakDeficitDate = flow.rawDate
                peakDeficitReason = "${flow.kind.labelRu}: ${flow.bankName} • ${flow.title}"
            }
            val projectedWithLiquid = startingLiquidLiquidity + runningPool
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
                    projectedLiquidityBalanceKopecks = projectedWithLiquid,
                    isOverdue = flow.isOverdue,
                    creditCardId = flow.creditCardId,
                    depositId = flow.depositId
                )
            )
            if (flow.creditCardId != null && flow.kind == WaterfallEventKind.CREDIT_GRACE_END) {
                cardCoverage[flow.creditCardId] = when {
                    runningPool >= 0L -> CardCoverageStatus.COVERED_BY_DEPOSITS
                    projectedWithLiquid >= 0L -> CardCoverageStatus.COVERED_WITH_DAILY
                    else -> CardCoverageStatus.NEEDS_TOPUP
                }
            }
        }

        val requiredDailyLiquidity = (-minRunningPool).coerceAtLeast(0L)
        val liquidityDelta = startingLiquidLiquidity - requiredDailyLiquidity

        val releaseBuckets = buildReleaseBuckets(sortedFlows, today)

        return CarouselAnalyticsSnapshot(
            today = today,
            dailySavingsBalanceKopecks = liquidDailySavings,
            dailySavingsTotalKopecks = dailySavingsTotal,
            protectedDailySavingsTotalKopecks = protectedDailySavingsTotal,
            protectedMinBalanceTotalKopecks = protectedMinBalanceTotal,
            availableNowMinBalanceKopecks = availableNowMinBalance,
            startingLiquidLiquidityKopecks = startingLiquidLiquidity,
            minBalanceSavingsTotalKopecks = minBalanceSavingsTotal,
            fixedDepositsTotalKopecks = fixedDepositsTotal,
            totalWorkingCapitalKopecks = totalWorkingCapital,
            carouselCapitalKopecks = carouselCapital,
            ownCapitalKopecks = ownCapital,
            totalCreditLimitKopecks = totalCreditLimit,
            totalCreditDebtKopecks = totalCreditDebt,
            netCarouselPositionKopecks = netCarouselPosition,
            totalPortfolioNetKopecks = totalPortfolioNet,
            requiredDailyLiquidityKopecks = requiredDailyLiquidity,
            liquidityDeltaKopecks = liquidityDelta,
            peakDeficitDate = peakDeficitDate,
            peakDeficitReason = peakDeficitReason,
            calendarMonthProfitKopecks = calendarMonthProfit,
            averageMonthlyProfitKopecks = averageMonthlyProfit,
            totalPortfolioMonthProfitKopecks = totalPortfolioMonthProfit,
            totalPortfolioAvgMonthProfitKopecks = totalPortfolioAvgMonthProfit,
            weightedAverageRateBps = weightedRateBps,
            creditUtilizationPercent = creditUtilizationPercent,
            debtCoveragePercent = debtCoveragePercent,
            waterfallSteps = waterfallSteps,
            releaseBuckets = releaseBuckets,
            upcomingReleases = upcomingReleases.sortedWith(
                compareBy<UpcomingFundRelease> { it.date }.thenBy { it.isSavingsPayout }
            ),
            cardCoverage = cardCoverage,
            protectedAccounts = protectedByDepositId.values.sortedByDescending { it.rateBps },
            bucketSummaries = bucketSummaries,
            activeFixedDepositCount = activeFixedCount,
            activeDailySavingsCount = activeDailyCount,
            activeMinBalanceSavingsCount = activeMinBalCount
        )
    }

    private fun computeWeightedRateBps(calcs: List<DepositCalculation>): Int {
        val total = calcs.sumOf { it.deposit.principalKopecks.coerceAtLeast(0L) }
        if (total <= 0L) return 0
        val weightedSum = calcs.fold(BigDecimal.ZERO) { acc, calc ->
            val bal = calc.deposit.principalKopecks.coerceAtLeast(0L)
            acc.add(BigDecimal(bal).multiply(BigDecimal(calc.effectiveRateBps), MC), MC)
        }
        return weightedSum.divide(BigDecimal(total), 0, RoundingMode.HALF_UP).toInt()
    }

    private fun weightedAverageRateBpsExcluding(
        calcs: List<DepositCalculation>,
        excludedDepositId: Long
    ): Int? {
        val others = calcs.filter { it.deposit.id != excludedDepositId && it.deposit.principalKopecks > 0L }
        if (others.isEmpty()) return null
        return computeWeightedRateBps(others)
    }

    private fun buildBucketSummaries(
        totalWorkingCapital: Long,
        fixedCalcs: List<DepositCalculation>,
        dailyCalcs: List<DepositCalculation>,
        minBalCalcs: List<DepositCalculation>
    ): List<PortfolioBucketSummary> {
        val entries = listOf(
            Triple(DepositProductType.DEPOSIT, "Вклады", fixedCalcs),
            Triple(DepositProductType.SAVINGS_DAILY, "Ежедневный %", dailyCalcs),
            Triple(DepositProductType.SAVINGS_MIN_BALANCE, "Мин. остаток", minBalCalcs)
        )
        return entries.mapNotNull { (type, label, calcs) ->
            if (calcs.isEmpty()) return@mapNotNull null
            val amount = calcs.sumOf { it.deposit.principalKopecks.coerceAtLeast(0L) }
            val share = if (totalWorkingCapital > 0L) {
                ((amount.toDouble() * 100.0) / totalWorkingCapital.toDouble()).roundToInt().coerceIn(0, 100)
            } else {
                0
            }
            PortfolioBucketSummary(
                productType = type,
                labelRu = label,
                count = calcs.size,
                amountKopecks = amount,
                sharePercent = share,
                weightedRateBps = computeWeightedRateBps(calcs)
            )
        }
    }

    private fun computePortfolioMonthProfit(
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
                    val effectiveEndExcl = calc.plannedEndDate?.let { minOf(it, nextMonthStart) } ?: nextMonthStart
                    var cursor = effectiveStart
                    while (cursor < effectiveEndExcl) {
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
                    val effectiveEndExcl = calc.plannedEndDate?.let { minOf(it, nextMonthStart) } ?: nextMonthStart
                    var cursor = effectiveStart
                    while (cursor < effectiveEndExcl) {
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

    private fun computePortfolioAverageMonthlyProfit(depositCalcs: List<DepositCalculation>): Long {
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
