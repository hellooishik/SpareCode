package com.sparecode.app

import com.google.firebase.Timestamp
import com.sparecode.app.ui.expiryLabel
import com.sparecode.app.ui.formatDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class FormatTest {
    private val locale = Locale.getDefault()
    private val zone = TimeZone.getDefault()

    @Before fun pinLocale() {
        Locale.setDefault(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After fun restoreLocale() {
        Locale.setDefault(locale)
        TimeZone.setDefault(zone)
    }

    private fun inMs(ms: Long) = Timestamp(Date(System.currentTimeMillis() + ms))
    private fun hours(h: Long) = TimeUnit.HOURS.toMillis(h)

    @Test fun formatDateIsMediumStyle() {
        // 2026-03-05T10:00:00Z
        assertEquals("Mar 5, 2026", formatDate(Timestamp(Date(1_772_704_800_000L))))
    }

    @Test fun expiryLabelToday() = assertEquals("Expires today", expiryLabel(inMs(hours(3))))

    @Test fun expiryLabelTomorrow() = assertEquals("Expires tomorrow", expiryLabel(inMs(hours(30))))

    @Test fun expiryLabelDays() {
        assertEquals("Expires in 3 days", expiryLabel(inMs(hours(24 * 3 + 2))))
        assertEquals("Expires in 30 days", expiryLabel(inMs(hours(24 * 30 + 2))))
    }

    @Test fun expiryLabelLongExpired() = assertEquals("Expired", expiryLabel(inMs(-hours(48))))

    @Test fun justExpiredShowsExpired() = assertEquals("Expired", expiryLabel(inMs(-hours(1))))
}
