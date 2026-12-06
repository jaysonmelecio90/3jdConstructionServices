package com.jcm.threejd.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test fun parsesWebsiteDecimals() {
        assertEquals(123450L, Money.parse("1234.50"))
        assertEquals(123450L, Money.parse("1234.5"))
        assertEquals(100L, Money.parse("1"))
        assertEquals(5L, Money.parse("0.05"))
        assertEquals(5L, Money.parse(".05"))
        assertEquals(-522919706L, Money.parse("-5229197.06"))
        assertEquals(895023206L, Money.parse("8950232.06"))
        assertEquals(123450L, Money.parse("₱1,234.50"))
    }

    @Test fun roundsHalfUpBeyondTwoDecimals() {
        assertEquals(1235L, Money.parse("12.345"))
        assertEquals(1234L, Money.parse("12.344"))
    }

    @Test fun rejectsJunk() {
        assertNull(Money.parse(null))
        assertNull(Money.parse(""))
        assertNull(Money.parse("abc"))
        assertNull(Money.parse("1.2.3"))
        assertNull(Money.parse("-"))
    }

    @Test fun formats() {
        assertEquals("₱1,234.50", Money.format(123450))
        assertEquals("₱0.05", Money.format(5))
        assertEquals("−₱5,229,197.06", Money.format(-522919706))
        assertEquals("1234.50", Money.toDecimal(123450))
        assertEquals("-0.05", Money.toDecimal(-5))
    }

    @Test fun bankBalanceMatchesWebsiteFigure() {
        // Live dashboard on 2026-12-06: in 3,750,000.00; out 8,979,197.06 -> -5,229,197.06
        val moneyIn = Money.parse("3750000.00")!!
        val out = Money.parse("8950232.06")!! + Money.parse("27065.00")!! + Money.parse("400.00")!! + Money.parse("1500.00")!!
        assertEquals("−₱5,229,197.06", Money.format(moneyIn - out))
    }
}
