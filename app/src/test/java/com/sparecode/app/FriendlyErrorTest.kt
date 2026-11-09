package com.sparecode.app

import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.FirebaseFunctionsException.Code
import com.sparecode.app.ui.friendlyMessage
import com.sparecode.app.ui.isTransientError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FriendlyErrorTest {
    // The constructor is Kotlin-internal (public in bytecode), so build it reflectively.
    private fun fn(code: Code, message: String = "msg"): FirebaseFunctionsException =
        FirebaseFunctionsException::class.java
            .getConstructor(String::class.java, Code::class.java, Any::class.java)
            .newInstance(message, code, null)

    @Test fun offline() {
        val offline = "You're offline. Check your connection and try again"
        assertEquals(offline, friendlyMessage(fn(Code.UNAVAILABLE)))
        assertEquals(offline, friendlyMessage(FirebaseFirestoreException("x", FirebaseFirestoreException.Code.UNAVAILABLE)))
    }

    @Test fun rateLimited() =
        assertEquals("Too many attempts. Please try again in a while.", friendlyMessage(fn(Code.RESOURCE_EXHAUSTED, "Too many listings")))

    @Test fun functionNotDeployed() {
        val soon = "Payments are being set up and will be available soon"
        assertEquals(soon, friendlyMessage(fn(Code.UNIMPLEMENTED)))
        assertEquals(soon, friendlyMessage(fn(Code.NOT_FOUND, "NOT_FOUND")))
    }

    @Test fun serverNotFoundWithRealMessageIsShown() =
        assertEquals("Listing not found", friendlyMessage(fn(Code.NOT_FOUND, "Listing not found")))

    @Test fun otherErrorsShowTheirMessage() {
        assertEquals("You can't buy your own coupon", friendlyMessage(fn(Code.FAILED_PRECONDITION, "You can't buy your own coupon")))
        assertEquals("Enter a valid email", friendlyMessage(IllegalArgumentException("Enter a valid email")))
        assertEquals("Something went wrong", friendlyMessage(RuntimeException()))
    }

    @Test fun transientErrors() {
        for (code in listOf(Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED, Code.INTERNAL, Code.UNKNOWN)) {
            assertTrue(code.name, isTransientError(fn(code)))
        }
        assertTrue(isTransientError(IOException("reset")))
        for (code in listOf(Code.FAILED_PRECONDITION, Code.PERMISSION_DENIED, Code.INVALID_ARGUMENT, Code.NOT_FOUND)) {
            assertFalse(code.name, isTransientError(fn(code)))
        }
    }
}
