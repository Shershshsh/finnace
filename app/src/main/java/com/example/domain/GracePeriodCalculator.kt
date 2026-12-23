package com.example.domain

import com.example.data.local.CreditCardEntity
import com.example.data.local.DepositEntity
import com.example.data.local.SavingsMovementEntity
import java.math.BigDecimal
import java.math.RoundingMode

enum class GraceMode(val storageKey: String, val titleRu: String, val subtitleRu: String) {
    STATEMENT_BASED(
        storageKey = "STATEMENT_BASED",
        titleRu = "От расчётной даты",
        subtitleRu = "Честный/расчётный грейс: выписка в заданный день + платёжный период"
    ),
    PURCHASE_BASED(
        storageKey = "PURCHASE_BASED",
        titleRu = "От даты покупки",
        subtitleRu = "Отсчёт заданного числа дней с даты первой траты в периоде"
    ),
    CALENDAR_MONTH_END(
        storageKey = "CALENDAR_MONTH_END",
        titleRu = "До конца месяца",
        subtitleRu = "Беспроцентный период до последнего дня календарного месяца (0% при закрытии в срок)"
    );

    companion object {
        fun fromKey(key: String): GraceMode =
            entries.firstOrNull { it.storageKey == key } ?: STATEMENT_BASED
    }
}

enum class GraceUrgency {
    NO_DEBT,
    SAFE,
    UPCOMING,
    URGENT,
    OVERDUE
}

data class CreditCardStatus(
    val card: CreditCardEntity,
    val mode: GraceMode,
    val availableLimitKopecks: Long,
    val utilizationFraction: Float,
    val graceEndDate: CalendarDate?,
    val daysToGraceEnd: Int?,
    val nextMinPaymentDate: CalendarDate?,
    val daysToMinPayment: Int?,
    val minPaymentAmountKopecks: Long,
    val currentPeriodStartDate: CalendarDate?,
    val urgency: GraceUrgency
)

enum class ScheduleEventType(val labelRu: String) {
    CREDIT_MIN_PAYMENT("Мин. платёж"),
    CREDIT_GRACE_END("Конец грейса"),
    DEPOSIT_MATURITY("Закрытие вклада"),
    SAVINGS_PAYOUT("Выплата процентов"),
    SAVINGS_PROMO_END("Конец промо-ставки"),
    SAVINGS_PLANNED_END("План. закрытие счёта")
}

data class PaymentScheduleEvent(
    val id: String,
    val date: CalendarDate,
    val daysUntil: Int,
    val type: ScheduleEventType,
    val title: String,
    val bankName: String,
    val subtitle: String,
    val amountKopecks: Long,
    val creditCardId: Long? = null,
    val depositId: Long? = null,
    val isUrgent: Boolean = daysUntil <= 5
)

object GracePeriodCalculator {

    private const val MIN_DAYS_BEFORE_FIRST_PURCHASE_PAYMENT = 20
    private const val PURCHASE_PAYMENT_MATCH_WINDOW_DAYS = 20
    private const val MAX_EXPIRED_DEPOSIT_SCHEDULE_DAYS = 30

    /**
     * Returns the billing-cycle start date (most recent statementDay <= referenceDate).
     */
    fun statementCycleStartFor(referenceDate: CalendarDate, statementDay: Int): CalendarDate {
        val stmtDay = statementDay.coerceIn(1, 31)
        val thisMonthStmt = referenceDate.withDayOfMonthClamped(stmtDay)
        return if (referenceDate >= thisMonthStmt) {
            thisMonthStmt
        } else {
            referenceDate.plusMonths(-1).withDayOfMonthClamped(stmtDay)
        }
    }

    /**
     * Returns the last calendar day of the month containing [referenceDate].
     */
    fun endOfCalendarMonth(referenceDate: CalendarDate): CalendarDate {
        return CalendarDate(
            referenceDate.year,
            referenceDate.month,
            CalendarDate.daysInMonth(referenceDate.year, referenceDate.month)
        )
    }

    /**
     * Returns the first statement close date strictly AFTER [anchorDate].
     */
    fun nextStatementStrictlyAfter(anchorDate: CalendarDate, statementDay: Int): CalendarDate {
        val stmtDay = statementDay.coerceIn(1, 31)
        val sameMonth = anchorDate.withDayOfMonthClamped(stmtDay)
        return if (sameMonth > anchorDate) {
            sameMonth
        } else {
            anchorDate.plusMonths(1).withDayOfMonthClamped(stmtDay)
        }
    }

    /**
     * When a user adds a brand-new card that already carries an older existing debt,
     * pre-settles any past-due minimum payments strictly before [today] so the newly
     * onboarded card does not show phantom overdue alerts for past months already paid
     * before installing the app. Future due dates (>= today) are never skipped.
     */
    fun computeInitialSettledMinPaymentEpochDay(
        mode: GraceMode,
        graceDays: Int,
        statementDay: Int,
        paymentPeriodDays: Int,
        minPaymentDay: Int,
        graceStartEpochDay: Long?,
        today: CalendarDate = CalendarDate.today()
    ): Long? {
        val safeGraceDays = graceDays.coerceIn(15, 365)
        return when (mode) {
            GraceMode.STATEMENT_BASED -> {
                val stmtDay = statementDay.coerceIn(1, 31)
                val payWindow = paymentPeriodDays.coerceIn(5, 60)
                val cycleStart = graceStartEpochDay?.let { CalendarDate.fromEpochDay(it) }
                    ?: statementCycleStartFor(today, stmtDay)
                val graceEnd = cycleStart.plusDays(safeGraceDays)

                var statementClose = nextStatementStrictlyAfter(cycleStart, stmtDay)
                var latestPastStatement: CalendarDate? = null
                var guard = 0
                while (guard < 24) {
                    val due = statementClose.plusDays(payWindow)
                    if (due >= graceEnd || due >= today) break
                    latestPastStatement = statementClose
                    statementClose = statementClose.plusMonths(1).withDayOfMonthClamped(stmtDay)
                    guard++
                }
                latestPastStatement?.toEpochDay()
            }
            GraceMode.PURCHASE_BASED -> {
                val payDay = minPaymentDay.coerceIn(1, 31)
                val graceStart = graceStartEpochDay?.let { CalendarDate.fromEpochDay(it) } ?: today
                val graceEnd = graceStart.plusDays(safeGraceDays)

                var candidate = firstPurchaseBasedMinPayDate(graceStart, payDay)
                var latestPastDue: CalendarDate? = null
                var guard = 0
                while (candidate < graceEnd && candidate < today && guard < 24) {
                    latestPastDue = candidate
                    candidate = candidate.plusMonths(1).withDayOfMonthClamped(payDay)
                    guard++
                }
                latestPastDue?.toEpochDay()
            }
            GraceMode.CALENDAR_MONTH_END -> null
        }
    }

    fun calculateCardStatus(
        card: CreditCardEntity,
        today: CalendarDate = CalendarDate.today()
    ): CreditCardStatus {
        val mode = GraceMode.fromKey(card.graceMode)
        val debt = card.currentDebtKopecks.coerceAtLeast(0L)
        val limit = card.creditLimitKopecks.coerceAtLeast(0L)
        val available = (limit - debt).coerceAtLeast(0L)
        val utilization = if (limit > 0L) (debt.toFloat() / limit.toFloat()).coerceIn(0f, 1f) else 0f

        if (debt <= 0L) {
            return CreditCardStatus(
                card = card,
                mode = mode,
                availableLimitKopecks = available,
                utilizationFraction = 0f,
                graceEndDate = null,
                daysToGraceEnd = null,
                nextMinPaymentDate = null,
                daysToMinPayment = null,
                minPaymentAmountKopecks = 0L,
                currentPeriodStartDate = null,
                urgency = GraceUrgency.NO_DEBT
            )
        }

        val minPaymentAmount = computeMinPaymentKopecks(debt, card.minPaymentPercentBps)

        val (periodStart, graceEnd, upcomingMinPays) = when (mode) {
            GraceMode.STATEMENT_BASED -> computeStatementBasedDates(card, today)
            GraceMode.PURCHASE_BASED -> computePurchaseBasedDates(card, today)
            GraceMode.CALENDAR_MONTH_END -> computeCalendarMonthEndDates(card, today)
        }
        val nextMinPay = upcomingMinPays.firstOrNull()

        val daysToGrace = today.daysUntil(graceEnd)
        val daysToMin = nextMinPay?.let { today.daysUntil(it) }
        val minDays = listOfNotNull(daysToGrace, daysToMin).minOrNull() ?: daysToGrace

        val urgency = when {
            minDays < 0 -> GraceUrgency.OVERDUE
            minDays <= 5 -> GraceUrgency.URGENT
            minDays <= 14 -> GraceUrgency.UPCOMING
            else -> GraceUrgency.SAFE
        }

        return CreditCardStatus(
            card = card,
            mode = mode,
            availableLimitKopecks = available,
            utilizationFraction = utilization,
            graceEndDate = graceEnd,
            daysToGraceEnd = daysToGrace,
            nextMinPaymentDate = nextMinPay,
            daysToMinPayment = daysToMin,
            minPaymentAmountKopecks = minPaymentAmount,
            currentPeriodStartDate = periodStart,
            urgency = urgency
        )
    }

    fun upcomingMinPaymentDates(
        card: CreditCardEntity,
        today: CalendarDate = CalendarDate.today()
    ): List<CalendarDate> {
        if (card.currentDebtKopecks <= 0L) return emptyList()
        return when (GraceMode.fromKey(card.graceMode)) {
            GraceMode.STATEMENT_BASED -> computeStatementBasedDates(card, today).third
            GraceMode.PURCHASE_BASED -> computePurchaseBasedDates(card, today).third
            GraceMode.CALENDAR_MONTH_END -> emptyList()
        }
    }

    private fun computeCalendarMonthEndDates(
        card: CreditCardEntity,
        today: CalendarDate
    ): Triple<CalendarDate, CalendarDate, List<CalendarDate>> {
        val anchor = card.graceStartEpochDay?.let { CalendarDate.fromEpochDay(it) } ?: today
        val periodStart = CalendarDate(anchor.year, anchor.month, 1)
        val graceEnd = endOfCalendarMonth(anchor)
        return Triple(periodStart, graceEnd, emptyList())
    }

    private fun computeStatementBasedDates(
        card: CreditCardEntity,
        today: CalendarDate
    ): Triple<CalendarDate, CalendarDate, List<CalendarDate>> {
        val stmtDay = card.statementDay.coerceIn(1, 31)
        val graceDays = card.graceDays.coerceIn(15, 365)
        val paymentWindow = card.paymentPeriodDays.coerceIn(5, 60)

        val cycleStart = card.graceStartEpochDay?.let { CalendarDate.fromEpochDay(it) }
            ?: statementCycleStartFor(today, stmtDay)
        val graceEnd = cycleStart.plusDays(graceDays)
        val lastPaid = card.lastMinPaymentEpochDay?.let { CalendarDate.fromEpochDay(it) }

        var statementClose = nextStatementStrictlyAfter(cycleStart, stmtDay)
        val upcoming = mutableListOf<CalendarDate>()
        var guard = 0
        while (guard < 24) {
            val due = statementClose.plusDays(paymentWindow)
            if (due >= graceEnd) break
            val isPaid = lastPaid != null && lastPaid >= statementClose
            if (!isPaid) {
                upcoming.add(due)
            }
            statementClose = statementClose.plusMonths(1).withDayOfMonthClamped(stmtDay)
            guard++
        }

        return Triple(cycleStart, graceEnd, upcoming)
    }

    private fun computePurchaseBasedDates(
        card: CreditCardEntity,
        today: CalendarDate
    ): Triple<CalendarDate, CalendarDate, List<CalendarDate>> {
        val graceStart = card.graceStartEpochDay?.let { CalendarDate.fromEpochDay(it) } ?: today
        val graceEnd = graceStart.plusDays(card.graceDays.coerceIn(15, 365))
        val minPayDay = card.minPaymentDay.coerceIn(1, 31)
        val lastPaid = card.lastMinPaymentEpochDay?.let { CalendarDate.fromEpochDay(it) }

        var candidate = firstPurchaseBasedMinPayDate(graceStart, minPayDay)
        val upcoming = mutableListOf<CalendarDate>()
        var guard = 0
        while (candidate < graceEnd && guard < 24) {
            val isPaid = lastPaid != null && lastPaid >= candidate.plusDays(-PURCHASE_PAYMENT_MATCH_WINDOW_DAYS)
            if (!isPaid) {
                upcoming.add(candidate)
            }
            candidate = candidate.plusMonths(1).withDayOfMonthClamped(minPayDay)
            guard++
        }

        return Triple(graceStart, graceEnd, upcoming)
    }

    private fun firstPurchaseBasedMinPayDate(graceStart: CalendarDate, minPayDay: Int): CalendarDate {
        var candidate = graceStart.withDayOfMonthClamped(minPayDay)
        while (graceStart.daysUntil(candidate) < MIN_DAYS_BEFORE_FIRST_PURCHASE_PAYMENT) {
            candidate = candidate.plusMonths(1).withDayOfMonthClamped(minPayDay)
        }
        return candidate
    }

    fun computeMinPaymentKopecks(debtKopecks: Long, percentBps: Int): Long {
        if (debtKopecks <= 0L) return 0L
        val safeBps = percentBps.coerceIn(100, 10000)
        val computed = BigDecimal(debtKopecks)
            .multiply(BigDecimal(safeBps))
            .divide(BigDecimal(10000), 0, RoundingMode.HALF_UP)
            .toLong()
        return computed.coerceAtMost(debtKopecks).coerceAtLeast(100L.coerceAtMost(debtKopecks))
    }

    fun buildSchedule(
        cards: List<CreditCardEntity>,
        deposits: List<DepositEntity>,
        today: CalendarDate = CalendarDate.today(),
        horizonDays: Int = 90,
        movementsByDepositId: Map<Long, List<SavingsMovementEntity>> = emptyMap()
    ): List<PaymentScheduleEvent> {
        val events = mutableListOf<PaymentScheduleEvent>()
        val horizonDate = today.plusDays(horizonDays)

        for (card in cards) {
            if (card.currentDebtKopecks <= 0L) continue
            val mode = GraceMode.fromKey(card.graceMode)
            val status = calculateCardStatus(card, today)

            // 1. Full grace-period payoff event
            status.graceEndDate?.let { graceEnd ->
                if (graceEnd <= horizonDate) {
                    val days = today.daysUntil(graceEnd)
                    events.add(
                        PaymentScheduleEvent(
                            id = "grace_${card.id}_${graceEnd.toEpochDay()}",
                            date = graceEnd,
                            daysUntil = days,
                            type = ScheduleEventType.CREDIT_GRACE_END,
                            title = card.cardName,
                            bankName = card.bankName,
                            subtitle = "Полное погашение без процентов (${status.mode.titleRu})",
                            amountKopecks = card.currentDebtKopecks,
                            creditCardId = card.id,
                            isUrgent = days <= 5
                        )
                    )
                }
            }

            // 2. Exact upcoming monthly minimum payments up to graceEnd & horizonDate
            val upcomingMins = when (mode) {
                GraceMode.STATEMENT_BASED -> computeStatementBasedDates(card, today).third
                GraceMode.PURCHASE_BASED -> computePurchaseBasedDates(card, today).third
                GraceMode.CALENDAR_MONTH_END -> emptyList()
            }
            for (minDate in upcomingMins.take(4)) {
                if (minDate <= horizonDate) {
                    val days = today.daysUntil(minDate)
                    events.add(
                        PaymentScheduleEvent(
                            id = "min_${card.id}_${minDate.toEpochDay()}",
                            date = minDate,
                            daysUntil = days,
                            type = ScheduleEventType.CREDIT_MIN_PAYMENT,
                            title = card.cardName,
                            bankName = card.bankName,
                            subtitle = "Обязательный платёж ${MoneyFormatter.formatRateBps(card.minPaymentPercentBps)}",
                            amountKopecks = status.minPaymentAmountKopecks,
                            creditCardId = card.id,
                            isUrgent = days <= 5
                        )
                    )
                }
            }
        }

        val oldestExpiredDeposit = today.plusDays(-MAX_EXPIRED_DEPOSIT_SCHEDULE_DAYS)
        for (deposit in deposits) {
            if (deposit.isClosed) continue
            val productType = DepositProductType.fromKey(deposit.productType)
            val info = DepositCalculator.calculate(
                deposit = deposit,
                today = today,
                movements = movementsByDepositId[deposit.id].orEmpty()
            )
            if (productType == DepositProductType.DEPOSIT) {
                val endDate = CalendarDate.fromEpochDay(deposit.endEpochDay)
                if (endDate in oldestExpiredDeposit..horizonDate) {
                    val days = today.daysUntil(endDate)
                    events.add(
                        PaymentScheduleEvent(
                            id = "dep_${deposit.id}_${endDate.toEpochDay()}",
                            date = endDate,
                            daysUntil = days,
                            type = ScheduleEventType.DEPOSIT_MATURITY,
                            title = deposit.title,
                            bankName = deposit.bankName,
                            subtitle = "Доход +${MoneyFormatter.formatKopecks(info.projectedProfitKopecks)}",
                            amountKopecks = deposit.principalKopecks + info.projectedProfitKopecks,
                            depositId = deposit.id,
                            isUrgent = days <= 7
                        )
                    )
                }
            } else {
                // Savings account: payout date + optional promo-rate end date
                info.nextPayoutDate?.let { payoutDate ->
                    val beforePlannedEnd = info.plannedEndDate == null || payoutDate <= info.plannedEndDate
                    if (payoutDate <= horizonDate && beforePlannedEnd) {
                        val days = today.daysUntil(payoutDate)
                        val extraTip = if (productType == DepositProductType.SAVINGS_MIN_BALANCE) {
                            val (_, _, nextEndExcl) = DepositCalculator.computeSavingsBillingPeriod(deposit.payoutDay, today)
                            val winEnd = nextEndExcl.plusDays(DepositCalculator.MIN_BALANCE_SAFE_WINDOW_DAYS)
                            "Окно снятия без потерь: ${nextEndExcl.formatShortRu()}–${winEnd.formatShortRu()}"
                        } else {
                            "Накопительный счёт (${productType.shortTitleRu})"
                        }
                        events.add(
                            PaymentScheduleEvent(
                                id = "sav_pay_${deposit.id}_${payoutDate.toEpochDay()}",
                                date = payoutDate,
                                daysUntil = days,
                                type = ScheduleEventType.SAVINGS_PAYOUT,
                                title = deposit.title,
                                bankName = deposit.bankName,
                                subtitle = "$extraTip · +${MoneyFormatter.formatKopecks(info.projectedProfitKopecks)}",
                                amountKopecks = info.projectedProfitKopecks,
                                depositId = deposit.id,
                                isUrgent = days <= 3
                            )
                        )
                    }
                }
                info.promoEndDate?.let { promoEnd ->
                    if (promoEnd in today..horizonDate && deposit.promoRateBps != null) {
                        val days = today.daysUntil(promoEnd)
                        events.add(
                            PaymentScheduleEvent(
                                id = "sav_promo_${deposit.id}_${promoEnd.toEpochDay()}",
                                date = promoEnd,
                                daysUntil = days,
                                type = ScheduleEventType.SAVINGS_PROMO_END,
                                title = deposit.title,
                                bankName = deposit.bankName,
                                subtitle = "Ставка снизится с ${MoneyFormatter.formatRateBps(deposit.promoRateBps)} до ${MoneyFormatter.formatRateBps(deposit.annualRateBps)}",
                                amountKopecks = deposit.principalKopecks,
                                depositId = deposit.id,
                                isUrgent = days <= 7
                            )
                        )
                    }
                }
                info.plannedEndDate?.let { plannedEnd ->
                    if (plannedEnd in oldestExpiredDeposit..horizonDate) {
                        val days = today.daysUntil(plannedEnd)
                        events.add(
                            PaymentScheduleEvent(
                                id = "sav_end_${deposit.id}_${plannedEnd.toEpochDay()}",
                                date = plannedEnd,
                                daysUntil = days,
                                type = ScheduleEventType.SAVINGS_PLANNED_END,
                                title = deposit.title,
                                bankName = deposit.bankName,
                                subtitle = "Плановый вывод со счёта (${productType.shortTitleRu})",
                                amountKopecks = deposit.principalKopecks,
                                depositId = deposit.id,
                                isUrgent = days <= 7
                            )
                        )
                    }
                }
            }
        }

        return events.sortedWith(compareBy<PaymentScheduleEvent> { it.date }.thenBy { it.type.ordinal })
    }
}
