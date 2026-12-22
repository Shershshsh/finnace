package com.example.domain

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Exact monetary formatting and expression evaluation backed by integer kopecks (Long)
 * and BigDecimal to guarantee zero floating-point rounding drift.
 */
object MoneyFormatter {

    fun formatKopecks(
        kopecks: Long,
        showSign: Boolean = false,
        alwaysShowKopecks: Boolean = false,
        currencySymbol: String = "₽"
    ): String {
        val isNegative = kopecks < 0
        val absVal = abs(kopecks)
        val rubles = absVal / 100L
        val kop = absVal % 100L

        val rublesFormatted = formatGroupedInteger(rubles)
        val amountPart = if (alwaysShowKopecks || kop != 0L) {
            "$rublesFormatted,${kop.toString().padStart(2, '0')}"
        } else {
            rublesFormatted
        }

        val prefix = when {
            isNegative -> "−"
            showSign && kopecks > 0 -> "+"
            else -> ""
        }
        return "$prefix$amountPart $currencySymbol"
    }

    fun formatCompactKopecks(kopecks: Long, showSign: Boolean = false): String {
        val absVal = abs(kopecks)
        val prefix = when {
            kopecks < 0 -> "−"
            showSign && kopecks > 0 -> "+"
            else -> ""
        }
        return when {
            absVal >= 100_000_000L -> {
                val millions = BigDecimal(absVal)
                    .divide(BigDecimal(100_000_000L), 1, RoundingMode.HALF_UP)
                    .stripTrailingZeros()
                    .toPlainString()
                    .replace('.', ',')
                "${prefix}${millions} млн ₽"
            }
            absVal >= 10_000_000L -> {
                val thousands = BigDecimal(absVal)
                    .divide(BigDecimal(100_000L), 0, RoundingMode.HALF_UP)
                    .toLong()
                "${prefix}$thousands тыс ₽"
            }
            else -> formatKopecks(kopecks, showSign = showSign)
        }
    }

    fun formatRateBps(bps: Int): String {
        val whole = bps / 100
        val frac = bps % 100
        return if (frac == 0) {
            "$whole%"
        } else {
            val fracStr = frac.toString().padStart(2, '0').trimEnd('0')
            "$whole,$fracStr%"
        }
    }

    fun parseRateToBps(input: String): Int? {
        val normalized = input.trim().replace(',', '.').replace("%", "").replace(" ", "")
        if (normalized.isEmpty()) return null
        val bd = normalized.toBigDecimalOrNull() ?: return null
        if (bd < BigDecimal.ZERO || bd > BigDecimal(200)) return null
        return bd.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).toInt()
    }

    fun parseRublesToKopecks(input: String): Long? {
        return evaluateExpressionToKopecks(input, allowTrailingOperator = false)
    }

    private val MAX_SAFE_RUBLES = BigDecimal("99999999999.99")

    /**
     * Evaluates simple arithmetic expressions like "1250,50+340-100" using BigDecimal.
     * Returns null if invalid, empty, exceeds safe bounds, or ends with a dangling operator
     * (unless allowTrailingOperator = true for live preview).
     */
    fun evaluateExpressionToKopecks(
        raw: String,
        allowTrailingOperator: Boolean = false
    ): Long? {
        val cleaned = raw.trim()
            .replace(" ", "")
            .replace("\u00A0", "")
            .replace(',', '.')
            .replace('−', '-')
        if (cleaned.isEmpty()) return null
        if (cleaned == "." || cleaned == "+" || cleaned == "-") return null

        val endsWithOperator = cleaned.endsWith('+') || cleaned.endsWith('-')
        if (endsWithOperator && !allowTrailingOperator) return null
        val effective = if (endsWithOperator) cleaned.dropLast(1) else cleaned
        if (effective.isEmpty()) return null

        var total = BigDecimal.ZERO
        var currentSign = 1
        var token = StringBuilder()
        var lastWasOperator = false

        fun flushToken(): Boolean {
            if (token.isEmpty()) return false
            val str = token.toString()
            if (str == ".") return false
            val value = str.toBigDecimalOrNull() ?: return false
            total = if (currentSign > 0) total.add(value) else total.subtract(value)
            token.clear()
            return true
        }

        for (i in effective.indices) {
            val ch = effective[i]
            when {
                ch.isDigit() || ch == '.' -> {
                    token.append(ch)
                    lastWasOperator = false
                }
                ch == '+' -> {
                    if (i == 0 || lastWasOperator) return null
                    if (!flushToken()) return null
                    currentSign = 1
                    lastWasOperator = true
                }
                ch == '-' -> {
                    if (i == 0 && token.isEmpty()) {
                        currentSign = -1
                        lastWasOperator = true
                    } else {
                        if (lastWasOperator) return null
                        if (!flushToken()) return null
                        currentSign = -1
                        lastWasOperator = true
                    }
                }
                else -> return null
            }
        }
        if (!flushToken()) return null
        if (total.abs() > MAX_SAFE_RUBLES) return null

        return total
            .multiply(BigDecimal(100))
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()
    }

    fun kopecksToEditableString(kopecks: Long): String {
        val sign = if (kopecks < 0L) "-" else ""
        val absVal = abs(kopecks)
        val rubles = absVal / 100L
        val kop = absVal % 100L
        return if (kop == 0L) {
            "$sign$rubles"
        } else {
            "$sign$rubles,${kop.toString().padStart(2, '0')}"
        }
    }

    private fun formatGroupedInteger(value: Long): String {
        val raw = value.toString()
        if (raw.length <= 3) return raw
        val sb = StringBuilder()
        var count = 0
        for (i in raw.length - 1 downTo 0) {
            sb.append(raw[i])
            count++
            if (count % 3 == 0 && i > 0) {
                sb.append('\u00A0')
            }
        }
        return sb.reverse().toString()
    }

    fun formatDaysRu(days: Int): String {
        val n = abs(days)
        val mod100 = n % 100
        val mod10 = n % 10
        val word = when {
            mod100 in 11..14 -> "дней"
            mod10 == 1 -> "день"
            mod10 in 2..4 -> "дня"
            else -> "дней"
        }
        return "$days $word"
    }
}
