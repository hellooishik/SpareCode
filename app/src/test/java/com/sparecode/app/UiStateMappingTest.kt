package com.sparecode.app

import com.google.firebase.firestore.FirebaseFirestoreException
import com.sparecode.app.ui.UiState
import com.sparecode.app.ui.asUiState
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UiStateMappingTest {
    @Test fun valueBecomesData() = runBlocking {
        assertEquals(listOf(UiState.Loading, UiState.Data("x")), flowOf<String?>("x").asUiState {}.toList())
    }

    @Test fun nullBecomesNotFound() = runBlocking {
        assertEquals(listOf(UiState.Loading, UiState.NotFound), flowOf<String?>(null).asUiState {}.toList())
    }

    @Test fun permissionDeniedBecomesNotFound() = runBlocking {
        val denied = flow<String?> {
            throw FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
        }
        assertEquals(listOf(UiState.Loading, UiState.NotFound), denied.asUiState {}.toList())
    }

    @Test fun otherErrorsBecomeRetryableError() = runBlocking {
        var retried = 0
        val states = flow<String?> { throw IllegalStateException("boom") }.asUiState { retried++ }.toList()
        assertEquals(UiState.Loading, states[0])
        val error = states[1]
        assertTrue(error is UiState.Error)
        assertEquals("boom", (error as UiState.Error).message)
        error.retry()
        assertEquals(1, retried)
    }

    @Test fun updatesKeepFlowing() = runBlocking {
        assertEquals(
            listOf(UiState.Loading, UiState.Data(1), UiState.NotFound, UiState.Data(2)),
            flowOf(1, null, 2).asUiState {}.toList(),
        )
    }
}
