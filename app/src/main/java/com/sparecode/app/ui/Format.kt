package com.sparecode.app.ui

import com.google.firebase.Timestamp
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

fun formatPrice(amount: Long) = "₹$amount"

fun formatDate(time: Timestamp): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM).format(time.toDate())

fun formatDateTime(time: Timestamp): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(time.toDate())

fun expiryLabel(expiresAt: Timestamp): String {
    val days = TimeUnit.MILLISECONDS.toDays(expiresAt.toDate().time - Date().time)
    return when {
        days < 0 -> "Expired"
        days == 0L -> "Expires today"
        days == 1L -> "Expires tomorrow"
        else -> "Expires in $days days"
    }
}
