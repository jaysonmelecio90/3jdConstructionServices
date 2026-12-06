package com.jcm.threejd.domain

import com.jcm.threejd.data.Entries
import com.jcm.threejd.data.ExpenseEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExpenseMathTest {
    @Test fun lineTotalIsExactInCentavos() {
        assertEquals(250_000L, ExpenseMath.lineTotal("10", "250"))
        assertEquals(33_333L, ExpenseMath.lineTotal("3", "111.11"))
        assertEquals(1_234L, ExpenseMath.lineTotal("0.5", "24.675"))   // 12.3375 -> 12.34 half-up
        assertEquals(1_000_000_00L, ExpenseMath.lineTotal("1,000", "₱1,000.00"))
    }

    @Test fun lineTotalNeedsBothNumbers() {
        assertNull(ExpenseMath.lineTotal("", "250"))
        assertNull(ExpenseMath.lineTotal("10", ""))
        assertNull(ExpenseMath.lineTotal("abc", "250"))
        assertNull(ExpenseMath.lineTotal("0", "250"))
    }

    @Test fun quantityCleanAndTrim() {
        assertEquals("10", ExpenseMath.cleanQty("10.000"))
        assertEquals("2.5", ExpenseMath.cleanQty(" 2.50 "))
        assertEquals("100", ExpenseMath.cleanQty("100"))
        assertNull(ExpenseMath.cleanQty(""))
        assertEquals("100", ExpenseMath.trimQty("100"))
        assertEquals("10", ExpenseMath.trimQty("10.000"))
        assertEquals("2.5", ExpenseMath.trimQty("2.500"))
    }

    @Test fun validationMatchesWebsiteRules() {
        assertEquals("Choose a project.", ExpenseMath.validate(null, "100", "", ""))
        assertEquals("Enter the amount.", ExpenseMath.validate("p", " ", "", ""))
        assertEquals("The amount is not a number.", ExpenseMath.validate("p", "12x", "", ""))
        assertEquals("The amount cannot be negative.", ExpenseMath.validate("p", "-5", "", ""))
        assertEquals("The quantity is not a number.", ExpenseMath.validate("p", "5", "two", ""))
        assertNull(ExpenseMath.validate("p", "1,250.50", "2", "625.25"))
    }

    @Test fun uploadPayloadUsesWebsiteFieldsAndDecimals() {
        val e = ExpenseEntity(
            uuid = "u", serverId = null, projectUuid = "proj", category = "material", entryDate = "2026-12-07",
            entryDateRaw = "2026-12-07", itemName = "Cement", payee = "Hardware", quantity = "10", unitPrice = 25_000,
            amount = 250_000, note = null, sourceSheet = "manual", createdAt = null, updatedAt = "",
        )
        assertEquals(
            """{"project_uuid":"proj","category":"material","entry_date":"2026-12-07","item_name":"Cement","payee":"Hardware",""" +
                """"quantity":"10","unit_price":"250.00","amount":"2500.00","note":null}""",
            Entries.expensePayload(e).toString(),
        )
    }

    @Test fun incomePayloadAllowsNoProject() {
        val i = com.jcm.threejd.data.IncomeEntity("u", null, null, "2026-12-07", 1_500_000_00, "Client A", "GCash", "TX-1", null, "")
        assertEquals(
            """{"project_uuid":null,"income_date":"2026-12-07","amount":"1500000.00","payer":"Client A","method":"GCash",""" +
                """"reference":"TX-1","note":null}""",
            Entries.incomePayload(i).toString(),
        )
    }
}
