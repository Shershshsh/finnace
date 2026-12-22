package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.TransactionType
import com.example.domain.CalendarDate
import com.example.domain.MoneyFormatter
import com.example.telemetry.AppTelemetry
import com.example.ui.AnalyticsPeriod
import com.example.ui.BalanceUiState
import com.example.ui.CategoryBreakdown
import com.example.ui.PeriodBarPoint
import com.example.ui.components.CategoryIcons
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.MoneyTextStyles
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(
    uiState: BalanceUiState,
    onSelectPeriod: (AnalyticsPeriod) -> Unit,
    onShiftPeriod: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val snapshot = uiState.analytics ?: return
    val financeColors = LocalFinanceColors.current

    var showExpensesTab by remember { mutableStateOf(true) }
    var highlightedIndex by remember(snapshot.periodLabel, showExpensesTab) { mutableIntStateOf(-1) }
    val accountMap = remember(uiState.allAccounts) { uiState.allAccounts.associateBy { it.id } }
    val categoryIds = remember(uiState.categories) { uiState.categories.mapTo(HashSet()) { it.id } }

    val activeBreakdown = if (showExpensesTab) snapshot.expenseByCategory else snapshot.incomeByCategory
    val activeTotal = if (showExpensesTab) snapshot.totalExpenseKopecks else snapshot.totalIncomeKopecks

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item(key = "analytics_header") {
            Column {
                Text(
                    text = "Аналитика",
                    style = MaterialTheme.typography.headlineLarge
                )
                Text(
                    text = "Структура расходов по категориям и банкам",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Period selector
        item(key = "period_selector") {
            val periods = AnalyticsPeriod.entries
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                periods.forEachIndexed { idx, period ->
                    SegmentedButton(
                        selected = uiState.analyticsPeriod == period,
                        onClick = { onSelectPeriod(period) },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = periods.size),
                        modifier = Modifier.testTag("analytics_period_${period.name}")
                    ) {
                        Text(period.labelRu, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // Date range navigation
        item(key = "period_navigator") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { onShiftPeriod(-1) },
                        modifier = Modifier.testTag("analytics_prev_period")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                            contentDescription = "Предыдущий период"
                        )
                    }
                    Text(
                        text = snapshot.periodLabel,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.testTag("analytics_period_label")
                    )
                    IconButton(
                        onClick = { onShiftPeriod(1) },
                        enabled = uiState.analyticsOffset < uiState.maxAnalyticsOffset,
                        modifier = Modifier.testTag("analytics_next_period")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "Следующий период"
                        )
                    }
                }
            }
        }

        // Income / Expense / Delta summary strip
        item(key = "summary_strip") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricMiniCard(
                    label = "Доходы",
                    value = "+${MoneyFormatter.formatCompactKopecks(snapshot.totalIncomeKopecks)}",
                    valueColor = financeColors.income,
                    modifier = Modifier.weight(1f)
                )
                MetricMiniCard(
                    label = "Расходы",
                    value = "−${MoneyFormatter.formatCompactKopecks(snapshot.totalExpenseKopecks)}",
                    valueColor = financeColors.expense,
                    modifier = Modifier.weight(1f)
                )
                MetricMiniCard(
                    label = when {
                        snapshot.totalIncomeKopecks <= 0L -> "Дельта"
                        snapshot.netDeltaKopecks < 0L -> "Дефицит"
                        else -> "Сбережено (${snapshot.savingsRatePercent}%)"
                    },
                    value = MoneyFormatter.formatCompactKopecks(snapshot.netDeltaKopecks, showSign = true),
                    valueColor = if (snapshot.netDeltaKopecks >= 0L) financeColors.income else financeColors.expense,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Donut chart card
        item(key = "donut_card") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "По категориям",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniToggleChip(
                                label = "Расходы",
                                selected = showExpensesTab,
                                onClick = {
                                    showExpensesTab = true
                                    AppTelemetry.logEvent("analytics_mode_toggled", mapOf("mode" to "EXPENSE"))
                                }
                            )
                            MiniToggleChip(
                                label = "Доходы",
                                selected = !showExpensesTab,
                                onClick = {
                                    showExpensesTab = false
                                    AppTelemetry.logEvent("analytics_mode_toggled", mapOf("mode" to "INCOME"))
                                }
                            )
                        }
                    }

                    if (activeBreakdown.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.DonutLarge,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "Нет операций за выбранный период",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        val highlighted = activeBreakdown.getOrNull(highlightedIndex)
                        CategoryDonutChart(
                            items = activeBreakdown,
                            highlightedIndex = highlightedIndex,
                            centerTitle = highlighted?.title ?: if (showExpensesTab) "Всего расходов" else "Всего доходов",
                            centerAmount = MoneyFormatter.formatKopecks(highlighted?.amountKopecks ?: activeTotal),
                            centerSub = highlighted?.let { "%.1f%% • %d оп.".format(it.sharePercent, it.transactionCount) }
                                ?: "${activeBreakdown.size} кат."
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                        // Interactive category rows with drill-down
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            activeBreakdown.forEachIndexed { idx, item ->
                                val isSelected = highlightedIndex == idx
                                val catColor = Color(item.colorHex)
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (isSelected) catColor.copy(alpha = 0.1f) else Color.Transparent
                                            )
                                            .clickable {
                                                val nextIndex = if (highlightedIndex == idx) -1 else idx
                                                highlightedIndex = nextIndex
                                                if (nextIndex >= 0) {
                                                    AppTelemetry.logEvent(
                                                        "analytics_category_drilldown",
                                                        mapOf(
                                                            "category" to item.title,
                                                            "amount_rub" to AppTelemetry.formatRubles(item.amountKopecks),
                                                            "tx_count" to item.transactionCount
                                                        )
                                                    )
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 10.dp)
                                            .testTag("analytics_cat_row_$idx"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(catColor.copy(alpha = 0.16f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = CategoryIcons.forKey(item.iconKey),
                                                contentDescription = item.title,
                                                tint = catColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = item.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = MoneyFormatter.formatKopecks(item.amountKopecks),
                                                    style = MoneyTextStyles.small
                                                )
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                LinearProgressIndicator(
                                                    progress = { (item.sharePercent / 100f).coerceIn(0f, 1f) },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(5.dp)
                                                        .clip(RoundedCornerShape(3.dp)),
                                                    color = catColor,
                                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                                    strokeCap = StrokeCap.Round
                                                )
                                                Text(
                                                    text = "%.1f%%".format(item.sharePercent),
                                                    style = MoneyTextStyles.caption,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }

                                    // Drill-down transactions for selected category
                                    AnimatedVisibility(visible = isSelected) {
                                        val expectedType = if (showExpensesTab) TransactionType.EXPENSE else TransactionType.INCOME
                                        val catTxs = remember(snapshot.periodTransactions, item, expectedType, categoryIds) {
                                            snapshot.periodTransactions.filter { tx ->
                                                val resolvedCatId = tx.categoryId?.takeIf { it in categoryIds }
                                                tx.type == expectedType && resolvedCatId == item.category?.id
                                            }
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 46.dp, end = 8.dp, top = 4.dp, bottom = 6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            catTxs.take(6).forEach { tx ->
                                                val accName = accountMap[tx.accountId]?.let { "${it.bankName} • ${it.name}" } ?: "Счёт"
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = buildString {
                                                            append(CalendarDate.fromEpochMillis(tx.timestampMillis).formatShortRu())
                                                            append(" · ")
                                                            append(if (tx.note.isNotBlank()) tx.note else accName)
                                                        },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        text = MoneyFormatter.formatKopecks(tx.amountKopecks),
                                                        style = MoneyTextStyles.caption
                                                    )
                                                }
                                            }
                                            if (catTxs.size > 6) {
                                                Text(
                                                    text = "+ ещё ${catTxs.size - 6} оп.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Dynamics Bar Chart
        if (snapshot.barSeries.any { it.incomeKopecks > 0L || it.expenseKopecks > 0L }) {
            item(key = "bar_dynamics") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Динамика за период", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LegendDot("Доход", financeColors.income)
                                LegendDot("Расход", financeColors.expense)
                            }
                        }
                        IncomeExpenseBarChart(
                            points = snapshot.barSeries,
                            incomeColor = financeColors.income,
                            expenseColor = financeColors.expense
                        )
                    }
                }
            }
        }

        // Expense Breakdown by Bank / Account
        if (snapshot.expenseByAccount.isNotEmpty()) {
            item(key = "by_bank_breakdown") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Расходы по банкам и счетам", style = MaterialTheme.typography.titleMedium)
                        snapshot.expenseByAccount.forEach { acc ->
                            val dotColor = Color(acc.colorHex)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                        Text(
                                            text = if (acc.bankName.isNotBlank() && acc.bankName != acc.title) {
                                                "${acc.bankName} • ${acc.title}"
                                            } else {
                                                acc.title
                                            },
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                    }
                                    Text(
                                        text = "${MoneyFormatter.formatKopecks(acc.amountKopecks)} (${"%.0f".format(acc.sharePercent)}%)",
                                        style = MoneyTextStyles.small
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { (acc.sharePercent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = dotColor,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    strokeCap = StrokeCap.Round
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricMiniCard(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MoneyTextStyles.small,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MiniToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun CategoryDonutChart(
    items: List<CategoryBreakdown>,
    highlightedIndex: Int,
    centerTitle: String,
    centerAmount: String,
    centerSub: String
) {
    val animProgress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 550),
        label = "donut_sweep"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(216.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(204.dp)) {
            val diameter = min(size.width, size.height)
            val strokeWidth = diameter * 0.17f
            val inset = strokeWidth / 2f + 6.dp.toPx()
            val arcSize = Size(diameter - inset * 2, diameter - inset * 2)
            val topLeft = Offset((size.width - arcSize.width) / 2f, (size.height - arcSize.height) / 2f)

            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth)
            )

            val total = items.sumOf { it.amountKopecks }.coerceAtLeast(1L)
            var startAngle = -90f
            val gapDeg = if (items.size > 1) 2.5f else 0f

            items.forEachIndexed { idx, item ->
                val rawSweep = (item.amountKopecks.toFloat() / total.toFloat()) * 360f * animProgress
                val sweep = (rawSweep - gapDeg).coerceAtLeast(minOf(rawSweep, 1.5f))
                val isFocused = highlightedIndex == -1 || highlightedIndex == idx
                val baseColor = Color(item.colorHex)
                val activeStroke = if (highlightedIndex == idx) strokeWidth * 1.18f else strokeWidth

                drawArc(
                    color = if (isFocused) baseColor else baseColor.copy(alpha = 0.25f),
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = activeStroke, cap = StrokeCap.Butt)
                )
                startAngle += rawSweep
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 36.dp)
        ) {
            Text(
                text = centerTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = centerAmount,
                style = MoneyTextStyles.medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = centerSub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun IncomeExpenseBarChart(
    points: List<PeriodBarPoint>,
    incomeColor: Color,
    expenseColor: Color
) {
    val maxVal = remember(points) {
        points.maxOfOrNull { maxOf(it.incomeKopecks, it.expenseKopecks) }?.coerceAtLeast(1L) ?: 1L
    }
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
        ) {
            val count = points.size.coerceAtLeast(1)
            val groupWidth = size.width / count
            val barWidth = (groupWidth * 0.28f).coerceIn(6.dp.toPx(), 18.dp.toPx())
            val gap = (barWidth * 0.25f).coerceAtLeast(2.dp.toPx())
            val chartHeight = size.height - 8.dp.toPx()

            // Horizontal hairline guides
            listOf(0f, 0.5f, 1f).forEach { frac ->
                val y = chartHeight * frac + 4.dp.toPx()
                drawLine(
                    color = gridColor.copy(alpha = 0.6f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            points.forEachIndexed { idx, point ->
                val centerX = groupWidth * idx + groupWidth / 2f
                val incHeight = (point.incomeKopecks.toFloat() / maxVal.toFloat()) * chartHeight
                val expHeight = (point.expenseKopecks.toFloat() / maxVal.toFloat()) * chartHeight

                if (incHeight > 0f) {
                    val h = incHeight.coerceAtLeast(3.dp.toPx())
                    drawRoundRect(
                        color = incomeColor,
                        topLeft = Offset(centerX - barWidth - gap / 2f, chartHeight - h + 4.dp.toPx()),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }
                if (expHeight > 0f) {
                    val h = expHeight.coerceAtLeast(3.dp.toPx())
                    drawRoundRect(
                        color = expenseColor,
                        topLeft = Offset(centerX + gap / 2f, chartHeight - h + 4.dp.toPx()),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            points.forEach { point ->
                Text(
                    text = point.label,
                    style = MoneyTextStyles.caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
