package com.sparecode.app

import com.sparecode.app.data.Listing
import com.sparecode.app.ui.localSearch
import com.sparecode.app.ui.suggestionsFor
import com.sparecode.app.ui.understand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSearchTest {
    private val brands = listOf("Swiggy", "Zomato", "MakeMyTrip", "BookMyShow", "Croma", "Tata CLiQ")

    private fun categoriesOf(q: String) = understand(q, brands).categories.filterValues { it >= 0.6f }.keys

    @Test fun partialWordsFindCategories() {
        assertTrue(categoriesOf("tra").contains("Travel"))
        assertTrue(categoriesOf("fo").contains("Food"))
        assertTrue(categoriesOf("fli").contains("Travel"))
        assertTrue(categoriesOf("mov").contains("Entertainment"))
        assertTrue(categoriesOf("lap").contains("Electronics"))
    }

    @Test fun typosStillMatch() {
        assertTrue(categoriesOf("flihgts").contains("Travel"))
        assertTrue(categoriesOf("biryanni").contains("Food"))
        assertTrue(understand("zomatto", brands).brands.contains("Zomato"))
    }

    @Test fun brandsByPrefix() {
        assertTrue(understand("swi", brands).brands.contains("Swiggy"))
        assertTrue(understand("make", brands).brands.contains("MakeMyTrip"))
    }

    @Test fun priceCapFilters() {
        val listings = listOf(
            Listing(id = "a", brandName = "Domino's", category = "Food", title = "Pizza 50% off", price = 80),
            Listing(id = "b", brandName = "Pizza Hut", category = "Food", title = "Large pizza deal", price = 300),
            Listing(id = "c", brandName = "Uber", category = "Travel", title = "₹100 off rides", price = 60),
        )
        val r = localSearch("pizza under ₹100", listings)
        assertEquals(listOf("a"), r.listingIds)
        assertEquals(listOf("c"), localSearch("tra", listings).listingIds)
    }

    @Test fun suggestionsWhileTyping() {
        val s = suggestionsFor("tra", brands, null)
        assertEquals("Travel deals", s.first().label)
    }
}
