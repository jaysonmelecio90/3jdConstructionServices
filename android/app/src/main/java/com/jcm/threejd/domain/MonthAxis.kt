package com.jcm.threejd.domain

import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * Months shown on a chart. The window ends at the latest month that has data (so a project that
 * finished months ago still shows its activity), runs back [count] months (null = from the first
 * month with data, at most [MAX_MONTHS]), and includes empty months as zero so gaps are visible.
 */
object MonthAxis {
    const val MAX_MONTHS = 24

    fun months(dataMonths: Collection<String>, count: Int?, today: YearMonth = YearMonth.now()): List<YearMonth> {
        val parsed = dataMonths.mapNotNull { runCatching { YearMonth.parse(it) }.getOrNull() }
        val end = parsed.maxOrNull() ?: today
        val first = parsed.minOrNull() ?: end
        val start = when (count) {
            null -> maxOf(first, end.minusMonths((MAX_MONTHS - 1).toLong()))
            else -> end.minusMonths((count - 1).coerceAtLeast(0).toLong())
        }
        val out = ArrayList<YearMonth>()
        var m = start
        while (!m.isAfter(end)) { out.add(m); m = m.plusMonths(1) }
        return out
    }

    /** "Jun", or "Jan '26" at the start of a year so the axis shows where years change. */
    fun short(m: YearMonth): String {
        val name = m.month.getDisplayName(TextStyle.SHORT, Locale.US)
        return if (m.monthValue == 1) "$name '${m.year % 100}" else name
    }

    fun long(m: YearMonth): String = m.month.getDisplayName(TextStyle.FULL, Locale.US) + " " + m.year
}
