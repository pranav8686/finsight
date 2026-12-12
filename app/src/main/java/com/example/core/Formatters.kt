package com.example.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToLong

object Formatters {
    private val istZone: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")

    /**
     * Formats integer paise into Indian Rupee lakh/crore grouping (e.g., ₹1,00,000.00).
     * Uses minus sign U+2212 for clean typographic alignment.
     */
    fun formatPaise(paise: Long, showDecimals: Boolean = true, signed: Boolean = false): String {
        val sign = when {
            paise < 0 -> "\u2212"
            signed && paise > 0 -> "+"
            else -> ""
        }
        val absPaise = abs(paise)
        val whole = absPaise / 100
        val rem = absPaise % 100
        val grouped = formatIndianInteger(whole)
        return if (showDecimals) {
            "${sign}₹$grouped.${rem.toString().padStart(2, '0')}"
        } else {
            "${sign}₹$grouped"
        }
    }

    fun formatRupees(amount: Double, showDecimals: Boolean = false, signed: Boolean = false): String {
        val paise = (amount * 100.0).roundToLong()
        return formatPaise(paise, showDecimals = showDecimals, signed = signed)
    }

    fun formatIndianInteger(value: Long): String {
        val digits = abs(value).toString()
        if (digits.length <= 3) return digits
        val lastThree = digits.takeLast(3)
        val prefix = digits.dropLast(3)
        val sb = StringBuilder()
        var i = prefix.length
        while (i > 0) {
            val start = maxOf(0, i - 2)
            if (sb.isNotEmpty()) sb.insert(0, ',')
            sb.insert(0, prefix.substring(start, i))
            i = start
        }
        return "$sb,$lastThree"
    }

    fun formatPct(pct: Double, signed: Boolean = true, decimals: Int = 2): String {
        val sign = when {
            pct < 0 -> "\u2212"
            signed && pct > 0 -> "+"
            else -> ""
        }
        return String.format(Locale.US, "%s%.${decimals}f%%", sign, abs(pct))
    }

    fun formatCrores(amountRupees: Double): String {
        val crores = amountRupees / 1e7
        return String.format(Locale.US, "₹%,.1f Cr", crores)
    }

    fun formatIstTimestamp(epochMillis: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a 'IST'", Locale.ENGLISH)
        sdf.timeZone = istZone
        return sdf.format(Date(epochMillis))
    }

    fun formatIstShortTime(epochMillis: Long): String {
        val sdf = SimpleDateFormat("dd MMM, HH:mm 'IST'", Locale.ENGLISH)
        sdf.timeZone = istZone
        return sdf.format(Date(epochMillis))
    }

    fun formatIsoDate(epochMillis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = istZone
        return sdf.format(Date(epochMillis))
    }
}
