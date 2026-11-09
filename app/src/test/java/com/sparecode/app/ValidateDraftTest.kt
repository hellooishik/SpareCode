package com.sparecode.app

import com.sparecode.app.data.CouponDraft
import com.sparecode.app.ui.validateCouponDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Date
import java.util.concurrent.TimeUnit

class ValidateDraftTest {
    private val now = 1_800_000_000_000L
    private fun hours(h: Long) = TimeUnit.HOURS.toMillis(h)
    private val good = CouponDraft(brandId = "swiggy", title = "50% off", code = "SAVE50", price = "120",
        expiresAt = Date(now + hours(24 * 10)))

    private fun check(draft: CouponDraft) = validateCouponDraft(draft, now)

    @Test fun validDraftPasses() = assertNull(check(good))

    @Test fun requiresBrand() = assertEquals("Choose a brand", check(good.copy(brandId = null)))

    @Test fun requiresTitleAndCode() {
        assertEquals("Describe the offer", check(good.copy(title = "   ")))
        assertEquals("Enter the coupon code", check(good.copy(code = "")))
    }

    @Test fun requiresPositiveWholePrice() {
        for (price in listOf("", "0", "-5", "abc", "12.5")) {
            assertEquals("price '$price'", "Enter a valid price", check(good.copy(price = price)))
        }
    }

    @Test fun requiresFutureExpiry() {
        assertEquals("Pick a future expiry date", check(good.copy(expiresAt = null)))
        assertEquals("Pick a future expiry date", check(good.copy(expiresAt = Date(now - 1))))
        assertEquals("Pick a future expiry date", check(good.copy(expiresAt = Date(now))))
    }

    @Test fun requiresAtLeast72Hours() {
        val msg = "Coupon must be valid for at least 3 more days"
        assertEquals(msg, check(good.copy(expiresAt = Date(now + hours(71)))))
        assertEquals(msg, check(good.copy(expiresAt = Date(now + hours(72) - 1))))
        assertNull(check(good.copy(expiresAt = Date(now + hours(72)))))
    }

    @Test fun firstFailingRuleWins() =
        assertEquals("Choose a brand", check(CouponDraft()))
}
