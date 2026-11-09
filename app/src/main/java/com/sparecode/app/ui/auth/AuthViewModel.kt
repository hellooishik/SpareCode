package com.sparecode.app.ui.auth

import android.content.Context
import android.util.Patterns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.sparecode.app.data.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AuthViewModel(private val auth: AuthRepository = AuthRepository()) : ViewModel() {

    val user = auth.userFlow.stateIn(viewModelScope, SharingStarted.Eagerly, auth.user)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    fun signIn(email: String, password: String) = run {
        requireEmail(email)
        auth.signIn(email.trim(), password)
    }

    fun signUp(name: String, email: String, password: String) = run {
        require(name.isNotBlank()) { "Please enter your name" }
        requireEmail(email)
        require(password.length >= 8) { "Use at least 8 characters for your password" }
        auth.signUp(name.trim(), email.trim(), password)
    }

    fun signInWithGoogle(context: Context) = run {
        GoogleSignIn.idToken(context)?.let { auth.signInWithGoogle(it) }
    }

    fun resetPassword(email: String) = run {
        requireEmail(email)
        auth.sendPasswordReset(email.trim())
        _notice.value = "Password reset link sent to ${email.trim()}"
    }

    fun signOut(context: Context) {
        auth.signOut()
        viewModelScope.launch { GoogleSignIn.signOut(context) }
    }

    fun clearMessages() {
        _error.value = null
        _notice.value = null
    }

    private fun requireEmail(email: String) =
        require(Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) { "Enter a valid email address" }

    private fun run(block: suspend () -> Unit) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            clearMessages()
            runCatching { block() }.onFailure { _error.value = friendly(it) }
            _busy.value = false
        }
    }

    private fun friendly(e: Throwable) = when (e) {
        is FirebaseAuthWeakPasswordException -> "That password is too weak"
        is FirebaseAuthUserCollisionException -> "An account already exists with this email"
        is FirebaseAuthInvalidUserException, is FirebaseAuthInvalidCredentialsException ->
            "Email or password is incorrect"
        else -> e.message ?: "Something went wrong"
    }
}
