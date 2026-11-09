package com.sparecode.app.data

import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class AuthRepository(
    private val auth: FirebaseAuth = Firebase.auth,
    private val db: FirebaseFirestore = Firebase.firestore,
) {
    val user: FirebaseUser? get() = auth.currentUser

    val userFlow: Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun signIn(email: String, password: String) {
        auth.signInWithEmailAndPassword(email, password).await()
    }

    suspend fun signUp(name: String, email: String, password: String) {
        val user = auth.createUserWithEmailAndPassword(email, password).await().user
            ?: error("Sign up failed")
        user.updateProfile(userProfileChangeRequest { displayName = name }).await()
        user.sendEmailVerification()
        // Also retried on every sign-in, so a failure here doesn't leave the account without a profile.
        runCatching { ensureProfile(name) }
    }

    suspend fun signInWithGoogle(idToken: String) {
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await().user
            ?: error("Google sign in failed")
        runCatching { ensureProfile() }
    }

    suspend fun sendPasswordReset(email: String) {
        auth.sendPasswordResetEmail(email).await()
    }

    suspend fun updateDisplayName(name: String) {
        auth.currentUser?.updateProfile(userProfileChangeRequest { displayName = name })?.await()
    }

    fun signOut() = auth.signOut()

    /** True when the signed-in user has the `admin` custom claim (set by functions/src/scripts/make-admin.ts). */
    suspend fun isAdmin(): Boolean =
        auth.currentUser?.getIdToken(true)?.await()?.claims?.get("admin") == true

    /**
     * Creates the signed-in user's profile if it's missing. Safe to call repeatedly. The fields
     * match the create rule in firestore.rules (profileOnly: name ≤ 100 chars, no other keys).
     */
    suspend fun ensureProfile(name: String = auth.currentUser?.displayName.orEmpty()) {
        val user = auth.currentUser ?: return
        val ref = db.collection("users").document(user.uid)
        val existing = ref.get().await()
        if (existing.exists()) {
            // A sign-in can create the profile before sign up has saved the name.
            if (name.isNotBlank() && existing.getString("name").isNullOrBlank()) ref.update("name", name.take(100)).await()
            return
        }
        ref.set(
            mapOf(
                "name" to name.take(100),
                "email" to user.email.orEmpty(),
                "photoUrl" to user.photoUrl?.toString().orEmpty(),
                "createdAt" to Timestamp.now(),
            )
        ).await()
    }
}
