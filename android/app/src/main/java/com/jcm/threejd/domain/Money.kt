package com.jcm.threejd.domain

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Money is exact: the website stores DECIMAL(…,2) and sends it as a string ("1234.50"); the phone
 * keeps it as a Long of centavos (123450). No floating point anywhere in the money path.
 */
object Money {
    private val grouping = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))

    /** "1234.5" / "1,234.50" / "-12" -> centavos; null for blank or unreadable input. */
    fun parse(text: String?): Long? {
        val t = text?.trim()?.replace(",", "")?.removePrefix("₱")?.trim() ?: return null
        if (t.isEmpty()) return null
        val m = Regex("""^(-)?(\d*)(?:\.(\d{0,6}))?$""").matchEntire(t) ?: return null
        val (neg, whole, frac) = m.destructured
        if (whole.isEmpty() && frac.isEmpty()) return null
        val wholePart = if (whole.isEmpty()) 0L else whole.toLongOrNull() ?: return null
        // Round half-up beyond 2 decimals (the website never sends more than 2, but be safe).
        val f = frac.padEnd(3, '0')
        var cents = wholePart * 100 + f.substring(0, 2).toLong()
        if (f[2] >= '5') cents += 1
        return if (neg == "-") -cents else cents
    }

    /** 123450 -> "₱1,234.50", -5000 -> "−₱50.00". */
    fun format(centavos: Long): String {
        val a = kotlin.math.abs(centavos)
        val s = "₱" + grouping.format(a / 100) + "." + (a % 100).toString().padStart(2, '0')
        return if (centavos < 0) "−$s" else s
    }

    /** Compact form for tight spaces: ₱1.2M, ₱350K. */
    fun compact(centavos: Long): String {
        val p = kotlin.math.abs(centavos) / 100.0
        val sign = if (centavos < 0) "−" else ""
        return sign + when {
            p >= 1_000_000 -> "₱%.1fM".format(Locale.US, p / 1_000_000)
            p >= 1_000 -> "₱%.0fK".format(Locale.US, p / 1_000)
            else -> "₱%.0f".format(Locale.US, p)
        }
    }

    /** Centavos back to the website's decimal string: 123450 -> "1234.50". */
    fun toDecimal(centavos: Long): String {
        val a = kotlin.math.abs(centavos)
        return (if (centavos < 0) "-" else "") + (a / 100) + "." + (a % 100).toString().padStart(2, '0')
    }
}
