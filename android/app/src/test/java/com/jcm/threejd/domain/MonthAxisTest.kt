package com.jcm.threejd.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth

class MonthAxisTest {
    private val data = listOf("2025-06", "2025-08", "2026-04", "2026-10")
    private val today = YearMonth.of(2026, 12)

    @Test fun windowEndsAtLatestData() {
        val m = MonthAxis.months(data, 6, today)
        assertEquals(6, m.size)
        assertEquals(YearMonth.of(2026, 5), m.first())
        assertEquals(YearMonth.of(2026, 10), m.last())
    }

    @Test fun allStartsAtFirstDataAndFillsGaps() {
        val m = MonthAxis.months(data, null, today)
        assertEquals(YearMonth.of(2025, 6), m.first())
        assertEquals(YearMonth.of(2026, 10), m.last())
        assertEquals(17, m.size) // every month, including empty ones
    }

    @Test fun allIsCappedAt24Months() {
        val m = MonthAxis.months(listOf("2020-01", "2026-10"), null, today)
        assertEquals(24, m.size)
        assertEquals(YearMonth.of(2026, 10), m.last())
    }

    @Test fun noDataUsesToday() {
        assertEquals(listOf(today), MonthAxis.months(emptyList(), 1, today))
    }

    @Test fun labels() {
        assertEquals("Jun", MonthAxis.short(YearMonth.of(2025, 6)))
        assertEquals("Jan '26", MonthAxis.short(YearMonth.of(2026, 1)))
        assertEquals("April 2026", MonthAxis.long(YearMonth.of(2026, 4)))
    }

    @Test fun niceAxisTop() {
        assertEquals(100L, com.jcm.threejd.ui.niceMax(0))
        assertEquals(200L, com.jcm.threejd.ui.niceMax(130))
        assertEquals(250L, com.jcm.threejd.ui.niceMax(201))
        assertEquals(500L, com.jcm.threejd.ui.niceMax(260))
        assertEquals(1000L, com.jcm.threejd.ui.niceMax(501))
        assertEquals(1000L, com.jcm.threejd.ui.niceMax(1000))
    }
}
