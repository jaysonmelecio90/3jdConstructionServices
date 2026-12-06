package com.jcm.threejd.domain

import java.math.BigDecimal
import java.math.RoundingMode

/** Rules of the expense form, kept apart from the screen so they are unit-tested (ExpenseMathTest). */
object ExpenseMath {
    private fun dec(s: String?): BigDecimal? =
        s?.trim()?.replace(",", "")?.removePrefix("₱")?.trim()?.takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()

    /** Quantity × unit price in centavos (rounded half-up), or null unless both are filled in. */
    fun lineTotal(qty: String, price: String): Long? {
        val q = dec(qty) ?: return null
        val p = dec(price) ?: return null
        if (q.signum() <= 0 || p.signum() < 0) return null
        return q.multiply(p).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
    }

    /** Quantity as the website stores it (up to 3 decimals, no trailing zeros), or null when blank. */
    fun cleanQty(qty: String): String? =
        dec(qty)?.setScale(3, RoundingMode.HALF_UP)?.stripTrailingZeros()?.toPlainString()

    /** "10.000" -> "10", "2.500" -> "2.5", "100" -> "100". */
    fun trimQty(q: String?): String? =
        q?.let { s -> if (s.contains('.')) s.trimEnd('0').trimEnd('.') else s }

    /** The website's rules (api/lib/sync_push.php). Returns the problem to show, or null when OK. */
    fun validate(projectUuid: String?, amount: String, qty: String, price: String): String? = when {
        projectUuid == null -> "Choose a project."
        amount.isBlank() -> "Enter the amount."
        Money.parse(amount) == null -> "The amount is not a number."
        Money.parse(amount)!! < 0 -> "The amount cannot be negative."
        qty.isNotBlank() && dec(qty) == null -> "The quantity is not a number."
        price.isNotBlank() && Money.parse(price) == null -> "The unit price is not a number."
        else -> null
    }
}
