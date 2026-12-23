package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.CarouselAnalyticsSnapshot
import com.example.domain.CashReleaseBucket
import com.example.domain.DepositProductType
import com.example.domain.LiquidityWaterfallStep
import com.example.domain.MoneyFormatter
import com.example.domain.UpcomingFundRelease
import com.example.domain.WaterfallEventKind
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.MoneyTextStyles

fun LazyListScope.carouselAnalyticsItems(
    snapshot: CarouselAnalyticsSnapshot,
    onOpenCarouselSubTab: (Int) -> Unit
) {
    if (!snapshot.hasAnyCarouselData) {
        item(key = "carousel_analytics_empty") {
            CarouselAnalyticsEmptyCard(onOpenCarouselSubTab = onOpenCarouselSubTab)
        }
        return
    }

    item(key = "carousel_liquidity_buffer") {
        LiquidityBufferCard(snapshot = snapshot)
    }

    item(key = "carousel_profit_yield") {
        ProfitAndYieldCard(snapshot = snapshot)
    }

    item(key = "carousel_cash_release") {
        CashReleaseHorizonCard(
            buckets = snapshot.releaseBuckets,
            releases = snapshot.upcomingReleases,
            onOpenSchedule = { onOpenCarouselSubTab(1) }
        )
    }

    item(key = "carousel_credit_health") {
        CreditHealthCompactCard(
            snapshot = snapshot,
            onOpenCards = { onOpenCarouselSubTab(0) },
            onOpenDeposits = { onOpenCarouselSubTab(2) }
        )
    }
}

@Composable
private fun LiquidityBufferCard(snapshot: CarouselAnalyticsSnapshot) {
    val financeColors = LocalFinanceColors.current
    var showWaterfall by remember { mutableStateOf(false) }

    val statusColor = when {
        snapshot.hasDeficit -> financeColors.expense
        snapshot.surplusAmountKopecks > 0L -> financeColors.income
        else -> MaterialTheme.colorScheme.primary
    }
    val statusText = when {
        snapshot.hasDeficit -> "Дефицит −${MoneyFormatter.formatCompactKopecks(snapshot.deficitAmountKopecks)}"
        snapshot.surplusAmountKopecks > 0L -> "Запас +${MoneyFormatter.formatCompactKopecks(snapshot.surplusAmountKopecks)}"
        else -> "Буфер в норме"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (snapshot.hasDeficit) 1.5.dp else 1.dp,
            color = if (snapshot.hasDeficit) financeColors.expense.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("carousel_liquidity_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WaterDrop,
                        contentDescription = null,
                        tint = financeColors.interestPayout,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Ликвидность (ежедн. %)",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = statusColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("carousel_liquidity_status_badge")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Нужно держать",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = MoneyFormatter.formatKopecks(snapshot.requiredDailyLiquidityKopecks),
                            style = MoneyTextStyles.medium,
                            color = if (snapshot.hasDeficit) financeColors.expense else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("carousel_required_daily_value")
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Доступно сейчас",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = MoneyFormatter.formatKopecks(snapshot.startingLiquidLiquidityKopecks),
                            style = MoneyTextStyles.medium,
                            color = financeColors.interestPayout,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("carousel_current_daily_value")
                        )
                        if (snapshot.availableNowMinBalanceKopecks > 0L) {
                            Text(
                                text = "в т.ч. ${MoneyFormatter.formatCompactKopecks(snapshot.availableNowMinBalanceKopecks)} с мин. ост.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (snapshot.protectedAccounts.isNotEmpty()) {
                val protectedSum = snapshot.protectedAccounts.sumOf { it.balanceKopecks }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = financeColors.warning.copy(alpha = 0.11f),
                    border = BorderStroke(1.dp, financeColors.warning.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("carousel_protected_accounts_notice")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = financeColors.warning,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Не учтено в буфере: ${MoneyFormatter.formatKopecks(protectedSum)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        snapshot.protectedAccounts.forEach { acc ->
                            val reason = when {
                                acc.isAutoProtected && acc.isManualProtected -> "высокий % + вручную"
                                acc.isAutoProtected && acc.baselineRateBps != null ->
                                    "невыгодно снимать (выше ср. ${MoneyFormatter.formatRateBps(acc.baselineRateBps)})"
                                else -> "исключён вручную"
                            }
                            Text(
                                text = "• ${acc.bankName} · ${acc.title} (${MoneyFormatter.formatRateBps(acc.rateBps)}): ${MoneyFormatter.formatCompactKopecks(acc.balanceKopecks)} — $reason",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            val insightText = when {
                snapshot.hasDeficit && snapshot.peakDeficitDate != null -> {
                    "Не хватает ${MoneyFormatter.formatKopecks(snapshot.deficitAmountKopecks)} к ${snapshot.peakDeficitDate.formatShortRu()} (${snapshot.peakDeficitReason.orEmpty()})"
                }
                snapshot.surplusAmountKopecks >= 100_000L -> {
                    "Свободно к переложению на вклад под более высокий %: ${MoneyFormatter.formatKopecks(snapshot.surplusAmountKopecks)}"
                }
                snapshot.requiredDailyLiquidityKopecks == 0L -> {
                    "Ближайшие погашения полностью перекрываются закрытием вкладов и окнами снятия"
                }
                else -> {
                    "Текущего буфера хватает на все ближайшие платежи"
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = statusColor.copy(alpha = 0.09f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = insightText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }

            if (snapshot.waterfallSteps.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showWaterfall = !showWaterfall }
                        .padding(horizontal = 4.dp, vertical = 10.dp)
                        .testTag("carousel_waterfall_toggle"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Расчёт по датам (${snapshot.waterfallSteps.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = if (showWaterfall) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (showWaterfall) "Свернуть расчёт" else "Раскрыть расчёт",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(visible = showWaterfall) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        snapshot.waterfallSteps.take(20).forEach { step ->
                            WaterfallStepRow(step = step)
                        }
                        if (snapshot.waterfallSteps.size > 20) {
                            Text(
                                text = "Показаны первые 20 из ${snapshot.waterfallSteps.size} шагов",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WaterfallStepRow(step: LiquidityWaterfallStep) {
    val financeColors = LocalFinanceColors.current
    val kindColor = when (step.kind) {
        WaterfallEventKind.DEPOSIT_MATURITY -> financeColors.income
        WaterfallEventKind.MIN_BALANCE_RELEASE -> financeColors.promoEnd
        WaterfallEventKind.SAVINGS_PLANNED_END -> MaterialTheme.colorScheme.primary
        WaterfallEventKind.SAVINGS_PAYOUT -> financeColors.interestPayout
        WaterfallEventKind.CREDIT_MIN_PAYMENT -> financeColors.warning
        WaterfallEventKind.CREDIT_GRACE_END -> financeColors.expense
    }
    val deltaColor = if (step.deltaKopecks >= 0L) {
        when (step.kind) {
            WaterfallEventKind.SAVINGS_PAYOUT -> financeColors.interestPayout
            WaterfallEventKind.MIN_BALANCE_RELEASE -> financeColors.promoEnd
            else -> financeColors.income
        }
    } else {
        financeColors.expense
    }
    val balanceColor = if (step.projectedLiquidityBalanceKopecks < 0L) {
        financeColors.expense
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(kindColor)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${step.date.formatShortRu()} · ${step.bankName} (${step.title})",
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (step.isOverdue) "${step.kind.labelRu} · просрочено" else step.kind.labelRu,
                style = MaterialTheme.typography.labelSmall,
                color = if (step.isOverdue) financeColors.expense else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = MoneyFormatter.formatKopecks(step.deltaKopecks, showSign = true),
                style = MoneyTextStyles.small,
                color = deltaColor
            )
            Text(
                text = "ост. ${MoneyFormatter.formatCompactKopecks(step.projectedLiquidityBalanceKopecks, showSign = true)}",
                style = MoneyTextStyles.caption,
                color = balanceColor
            )
        }
    }
}

@Composable
private fun ProfitAndYieldCard(snapshot: CarouselAnalyticsSnapshot) {
    val financeColors = LocalFinanceColors.current
    var showBreakdown by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("carousel_profit_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.TrendingUp,
                        contentDescription = null,
                        tint = financeColors.income,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Прибыль карусели",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                if (snapshot.weightedAverageRateBps > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "Ср. взвеш. ${MoneyFormatter.formatRateBps(snapshot.weightedAverageRateBps)}",
                            style = MoneyTextStyles.caption,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                .testTag("carousel_weighted_rate_badge")
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = financeColors.income.copy(alpha = 0.08f),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "За ${snapshot.today.formatMonthYearRu().substringBefore(" ").lowercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "+${MoneyFormatter.formatKopecks(snapshot.calendarMonthProfitKopecks)}",
                            style = MoneyTextStyles.medium,
                            color = financeColors.income,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("carousel_month_profit_value")
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = financeColors.interestPayout.copy(alpha = 0.08f),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "В среднем / мес",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            text = "+${MoneyFormatter.formatKopecks(snapshot.averageMonthlyProfitKopecks)}",
                            style = MoneyTextStyles.medium,
                            color = financeColors.interestPayout,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("carousel_avg_month_profit_value")
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                CompactStatColumn(
                    label = "В карусели",
                    value = MoneyFormatter.formatCompactKopecks(snapshot.carouselCapitalKopecks),
                    valueColor = MaterialTheme.colorScheme.onSurface
                )
                CompactStatColumn(
                    label = "Долг кредиток",
                    value = "−${MoneyFormatter.formatCompactKopecks(snapshot.totalCreditDebtKopecks)}",
                    valueColor = if (snapshot.totalCreditDebtKopecks > 0L) financeColors.expense else MaterialTheme.colorScheme.onSurfaceVariant
                )
                CompactStatColumn(
                    label = "Свои сверх долга",
                    value = MoneyFormatter.formatCompactKopecks(snapshot.ownCapitalKopecks),
                    valueColor = if (snapshot.ownCapitalKopecks > 0L) financeColors.income else MaterialTheme.colorScheme.onSurfaceVariant,
                    alignEnd = true
                )
            }

            if (snapshot.totalWorkingCapitalKopecks > 0L) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showBreakdown = !showBreakdown }
                        .padding(horizontal = 4.dp, vertical = 8.dp)
                        .testTag("carousel_breakdown_toggle"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Структура и ставки по долям",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = if (showBreakdown) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (showBreakdown) "Свернуть структуру" else "Показать структуру",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(visible = showBreakdown) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        snapshot.bucketSummaries.forEach { bucket ->
                            val color = when (bucket.productType) {
                                DepositProductType.DEPOSIT -> financeColors.income
                                DepositProductType.SAVINGS_DAILY -> financeColors.interestPayout
                                DepositProductType.SAVINGS_MIN_BALANCE -> financeColors.promoEnd
                            }
                            CapitalShareRow(
                                label = "${bucket.labelRu} (${bucket.count}) · ср. ${MoneyFormatter.formatRateBps(bucket.weightedRateBps)}",
                                amountKopecks = bucket.amountKopecks,
                                sharePercent = bucket.sharePercent,
                                color = color
                            )
                        }
                        if (snapshot.ownCapitalKopecks > 0L && snapshot.totalPortfolioAvgMonthProfitKopecks > 0L) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            Text(
                                text = "Справочно — весь портфель (включая свои ${MoneyFormatter.formatCompactKopecks(snapshot.ownCapitalKopecks)}): +${MoneyFormatter.formatKopecks(snapshot.totalPortfolioAvgMonthProfitKopecks)}/мес (за тек. мес.: +${MoneyFormatter.formatKopecks(snapshot.totalPortfolioMonthProfitKopecks)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CapitalShareRow(
    label: String,
    amountKopecks: Long,
    sharePercent: Int,
    color: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "${MoneyFormatter.formatCompactKopecks(amountKopecks)} ($sharePercent%)",
                style = MoneyTextStyles.caption,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LinearProgressIndicator(
            progress = { (sharePercent / 100f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round
        )
    }
}

@Composable
private fun CashReleaseHorizonCard(
    buckets: List<CashReleaseBucket>,
    releases: List<UpcomingFundRelease>,
    onOpenSchedule: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    var showAllReleases by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("carousel_releases_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Когда освободятся деньги",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                TextButton(
                    onClick = onOpenSchedule,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text("График", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(2.dp))
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }

            if (buckets.isEmpty() && releases.isEmpty()) {
                Text(
                    text = "Нет запланированных закрытий вкладов или выплат процентов.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                if (buckets.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        buckets.forEach { bucket ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bucket.labelRu,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                        val flowsText = buildString {
                                            if (bucket.inflowsKopecks > 0L) {
                                                append("+${MoneyFormatter.formatCompactKopecks(bucket.inflowsKopecks)}")
                                            }
                                            if (bucket.outflowsKopecks > 0L) {
                                                if (isNotEmpty()) append(" · ")
                                                append("−${MoneyFormatter.formatCompactKopecks(bucket.outflowsKopecks)}")
                                            }
                                        }
                                        Text(
                                            text = flowsText.ifEmpty { "Без движений" },
                                            style = MoneyTextStyles.caption,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = MoneyFormatter.formatCompactKopecks(bucket.netFreedKopecks, showSign = true),
                                            style = MoneyTextStyles.small,
                                            color = if (bucket.netFreedKopecks >= 0L) financeColors.income else financeColors.expense
                                        )
                                        if (bucket.depositMaturityCount > 0) {
                                            Text(
                                                text = "вкладов: ${bucket.depositMaturityCount}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (releases.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    val visibleReleases = if (showAllReleases) releases else releases.take(3)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        visibleReleases.forEach { rel ->
                            val badgeColor = if (rel.isSavingsPayout) financeColors.interestPayout else financeColors.income
                            val badgeText = if (rel.isSavingsPayout) "Проценты" else "Освобождение"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(badgeColor)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${rel.bankName} · ${rel.title}",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val whenText = when {
                                        rel.daysUntil < 0 -> "доступно сейчас"
                                        rel.daysUntil == 0 -> "сегодня"
                                        else -> "через ${MoneyFormatter.formatDaysRu(rel.daysUntil)}"
                                    }
                                    Text(
                                        text = "${rel.date.formatShortRu()} ($whenText) · $badgeText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "+${MoneyFormatter.formatKopecks(rel.totalAmountKopecks)}",
                                    style = MoneyTextStyles.small,
                                    color = badgeColor
                                )
                            }
                        }
                    }
                    if (releases.size > 3) {
                        TextButton(
                            onClick = { showAllReleases = !showAllReleases },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(if (showAllReleases) "Свернуть" else "Показать все (${releases.size})")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreditHealthCompactCard(
    snapshot: CarouselAnalyticsSnapshot,
    onOpenCards: () -> Unit,
    onOpenDeposits: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AccountBalance,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("Нагрузка и покрытие", style = MaterialTheme.typography.titleSmall)
                }
                val hasDebt = snapshot.totalCreditDebtKopecks > 0L
                val covColor = when {
                    !hasDebt -> financeColors.income
                    snapshot.debtCoveragePercent >= 100 -> financeColors.income
                    else -> financeColors.warning
                }
                val covLabel = if (!hasDebt) {
                    "Нет долга"
                } else {
                    "Покрытие ${snapshot.debtCoveragePercent}%"
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = covColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = covLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = covColor,
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .testTag("carousel_debt_coverage_badge")
                    )
                }
            }

            if (snapshot.totalCreditLimitKopecks > 0L) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Использовано лимита",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${snapshot.creditUtilizationPercent}% · ${MoneyFormatter.formatCompactKopecks(snapshot.totalCreditDebtKopecks)} из ${MoneyFormatter.formatCompactKopecks(snapshot.totalCreditLimitKopecks)}",
                            style = MoneyTextStyles.caption,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (snapshot.creditUtilizationPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = if (snapshot.creditUtilizationPercent > 70) financeColors.expense else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round
                    )
                }
            }

            if (snapshot.ownCapitalKopecks > 0L) {
                Text(
                    text = "Покрытие ограничено 100% от долга: свои ${MoneyFormatter.formatCompactKopecks(snapshot.ownCapitalKopecks)} не раздувают карусель.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenCards,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Кредитки", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenDeposits,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Вклады и счета", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun CarouselAnalyticsEmptyCard(onOpenCarouselSubTab: (Int) -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Savings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Text("Карусельная аналитика пуста", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Добавьте кредитные карты, вклады или накопительные счета — здесь появится расчёт буфера на ежедневном %, календарь освобождения денег и прогноз прибыли.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onOpenCarouselSubTab(0) }) {
                    Text("Кредитки")
                }
                OutlinedButton(onClick = { onOpenCarouselSubTab(2) }) {
                    Text("Вклады")
                }
            }
        }
    }
}

@Composable
private fun CompactStatColumn(
    label: String,
    value: String,
    valueColor: Color,
    alignEnd: Boolean = false
) {
    Column(
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MoneyTextStyles.small,
            color = valueColor
        )
    }
}
