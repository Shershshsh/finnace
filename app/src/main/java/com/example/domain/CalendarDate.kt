package com.example.domain

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

/**
 * Immutable calendar date compatible with minSdk 24 without requiring desugaring.
 * Month is 1..12, day is 1..31.
 */
data class CalendarDate(
    val year: Int,
    val month: Int,
    val day: Int
) : Comparable<CalendarDate> {

    override fun compareTo(other: CalendarDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    fun toEpochDay(): Long {
        val cal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day, 0, 0, 0)
        }
        return cal.timeInMillis / MILLIS_PER_DAY
    }

    fun toUtcMidnightMillis(): Long = toEpochDay() * MILLIS_PER_DAY

    fun toStartOfDayLocalMillis(): Long {
        val cal = Calendar.getInstance().apply {
            set(year, month - 1, day, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun toLocalMillisAtHour(hour: Int, minute: Int = 0): Long {
        val cal = Calendar.getInstance().apply {
            set(year, month - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun plusDays(days: Int): CalendarDate = fromEpochDay(toEpochDay() + days)

    fun plusMonths(months: Int): CalendarDate {
        val totalMonths = (year * 12 + (month - 1)) + months
        val targetYear = Math.floorDiv(totalMonths, 12)
        val targetMonth = Math.floorMod(totalMonths, 12) + 1
        val clampedDay = day.coerceAtMost(daysInMonth(targetYear, targetMonth))
        return CalendarDate(targetYear, targetMonth, clampedDay)
    }

    fun withDayOfMonthClamped(targetDay: Int): CalendarDate {
        return CalendarDate(year, month, targetDay.coerceIn(1, daysInMonth(year, month)))
    }

    fun daysUntil(other: CalendarDate): Int = (other.toEpochDay() - toEpochDay()).toInt()

    fun formatShortRu(): String = "$day ${MONTH_SHORT_GENITIVE[month - 1]}"

    fun formatFullRu(): String = "$day ${MONTH_GENITIVE[month - 1]} $year"

    fun formatMonthYearRu(): String = "${MONTH_NOMINATIVE[month - 1]} $year"

    fun formatNumeric(): String = "%02d.%02d.%04d".format(day, month, year)

    fun formatRelativeRu(today: CalendarDate = today()): String {
        val diff = today.daysUntil(this)
        return when (diff) {
            0 -> "Сегодня"
            -1 -> "Вчера"
            1 -> "Завтра"
            else -> if (year == today.year) formatShortRu() else formatFullRu()
        }
    }

    companion object {
        private const val MILLIS_PER_DAY = 86_400_000L

        private val MONTH_NOMINATIVE = listOf(
            "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
            "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
        )

        private val MONTH_GENITIVE = listOf(
            "января", "февраля", "марта", "апреля", "мая", "июня",
            "июля", "августа", "сентября", "октября", "ноября", "декабря"
        )

        private val MONTH_SHORT_GENITIVE = listOf(
            "янв", "фев", "мар", "апр", "мая", "июн",
            "июл", "авг", "сен", "окт", "ноя", "дек"
        )

        fun today(): CalendarDate {
            val cal = Calendar.getInstance()
            return CalendarDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun fromEpochMillis(millis: Long): CalendarDate {
            val cal = Calendar.getInstance().apply { timeInMillis = millis }
            return CalendarDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun fromUtcMillis(utcMillis: Long): CalendarDate {
            val cal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
                timeInMillis = utcMillis
            }
            return CalendarDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun fromEpochDay(epochDay: Long): CalendarDate {
            val cal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
                timeInMillis = epochDay * MILLIS_PER_DAY
            }
            return CalendarDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun isLeapYear(year: Int): Boolean =
            (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

        fun daysInYear(year: Int): Int = if (isLeapYear(year)) 366 else 365

        fun daysInMonth(year: Int, month: Int): Int {
            return when (month) {
                1, 3, 5, 7, 8, 10, 12 -> 31
                4, 6, 9, 11 -> 30
                2 -> if (isLeapYear(year)) 29 else 28
                else -> 30
            }
        }

        fun parseNumeric(input: String): CalendarDate? {
            val parts = input.trim().split(".", "-", "/")
            if (parts.size != 3) return null
            val d = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            val y = parts[2].toIntOrNull() ?: return null
            if (y !in 2000..2100 || m !in 1..12) return null
            val maxDay = daysInMonth(y, m)
            if (d !in 1..maxDay) return null
            return CalendarDate(y, m, d)
        }
    }
}
