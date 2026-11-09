package com.sparecode.app.ui

import com.google.firebase.Timestamp
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Rupees with Indian digit grouping and no paise, e.g. ₹1,25,000.
 * Done by hand because java.text.DecimalFormat (used on the JVM) can't do the 3-then-2 grouping
 * that Android's ICU NumberFormat does, so this behaves the same on device and in unit tests.
 */
fun formatPrice(amount: Long): String {
    val digits = if (amount < 0) (-amount).toString() else amount.toString()
    val grouped = if (digits.length <= 3) digits else {
        val head = digits.dropLast(3)
        head.reversed().chunked(2).joinToString(",").reversed() + "," + digits.takeLast(3)
    }
    return (if (amount < 0) "-₹" else "₹") + grouped
}

fun formatDate(time: Timestamp): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM).format(time.toDate())

fun formatDateTime(time: Timestamp): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(time.toDate())

fun expiryLabel(expiresAt: Timestamp): String {
    val left = expiresAt.toDate().time - Date().time
    val days = TimeUnit.MILLISECONDS.toDays(left)
    return when {
        left <= 0 -> "Expired"
        days == 0L -> "Expires today"
        days == 1L -> "Expires tomorrow"
        else -> "Expires in $days days"
    }
}
