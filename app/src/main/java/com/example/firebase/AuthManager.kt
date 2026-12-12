package com.example.firebase

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class AuthManager {

    val authStateFlow: Flow<FirebaseUser?> = callbackFlow {
        val listener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { auth ->
            trySend(auth.currentUser)
        }
        Firebase.auth.addAuthStateListener(listener)
        awaitClose { Firebase.auth.removeAuthStateListener(listener) }
    }

    fun currentUser(): FirebaseUser? = try {
        Firebase.auth.currentUser
    } catch (_: Exception) {
        null
    }

    /**
     * Silent returning-user sign-in via GetGoogleIdOption.
     */
    suspend fun attemptAutoSignIn(activityContext: Context): Result<FirebaseUser?> {
        if (Firebase.auth.currentUser != null) {
            return Result.success(Firebase.auth.currentUser)
        }
        return try {
            val clientId = activityContext.getString(R.string.default_web_client_id)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val credentialManager = CredentialManager.create(activityContext)
            val result = credentialManager.getCredential(activityContext, request)
            val user = exchangeCredential(result.credential)
            Result.success(user)
        } catch (_: NoCredentialException) {
            Result.success(null)
        } catch (_: GetCredentialCancellationException) {
            Result.success(null)
        } catch (e: Exception) {
            Log.d("FinSightAuth", "Silent auto sign-in skipped: ${e.message}")
            Result.success(null)
        }
    }

    /**
     * Interactive Google Sign-In button using GetSignInWithGoogleOption.
     */
    suspend fun onGoogleSignInClicked(activityContext: Context): Result<FirebaseUser> {
        return try {
            val clientId = activityContext.getString(R.string.default_web_client_id)
            val signInOption = GetSignInWithGoogleOption.Builder(clientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            val credentialManager = CredentialManager.create(activityContext)
            val result = credentialManager.getCredential(activityContext, request)
            val user = exchangeCredential(result.credential)
                ?: return Result.failure(IllegalStateException("Google Sign-In did not return a Firebase user."))
            Result.success(user)
        } catch (e: GetCredentialCancellationException) {
            Result.failure(IllegalStateException("Google Sign-In was cancelled."))
        } catch (e: GetCredentialException) {
            Log.e("FinSightAuth", "CredentialManager sign-in failed", e)
            Result.failure(IllegalStateException("Google Sign-In unavailable on this emulator or device: ${e.errorMessage ?: e.message}. You can continue with the isolated 60-Second Demo."))
        } catch (e: Exception) {
            Log.e("FinSightAuth", "Sign-in failed", e)
            Result.failure(e)
        }
    }

    private suspend fun exchangeCredential(credential: androidx.credentials.Credential): FirebaseUser? {
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCred = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
            val authResult = Firebase.auth.signInWithCredential(firebaseCred).await()
            return authResult.user
        }
        return null
    }

    suspend fun signOut(context: Context) {
        withContext(NonCancellable) {
            try {
                Firebase.auth.signOut()
            } catch (e: Exception) {
                Log.e("FinSightAuth", "Firebase signOut error", e)
            }
            try {
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.d("FinSightAuth", "ClearCredentialState note: ${e.message}")
            }
        }
    }
}
