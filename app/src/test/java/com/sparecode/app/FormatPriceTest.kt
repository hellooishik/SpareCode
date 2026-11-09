package com.sparecode.app

import com.sparecode.app.ui.formatPrice
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatPriceTest {
    @Test fun smallAmountsHaveNoSeparator() {
        assertEquals("₹0", formatPrice(0))
        assertEquals("₹99", formatPrice(99))
        assertEquals("₹999", formatPrice(999))
    }

    @Test fun usesIndianGrouping() {
        assertEquals("₹1,000", formatPrice(1_000))
        assertEquals("₹12,500", formatPrice(12_500))
        assertEquals("₹1,25,000", formatPrice(125_000))
        assertEquals("₹12,34,56,789", formatPrice(123_456_789))
    }

    @Test fun negativeAmounts() {
        assertEquals("-₹1,25,000", formatPrice(-125_000))
    }
}
