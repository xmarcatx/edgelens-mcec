package it.uniroma1.edgelens.data.firebase

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

data class AppUser(val uid: String, val email: String?, val isAnonymous: Boolean)

/**
 * Firebase Authentication (email/password + anonymous guest).
 * When Firebase is not configured (no google-services.json) a local guest user is used.
 */
class AuthRepository(private val firebaseEnabled: Boolean) {
    private val auth: FirebaseAuth? get() = if (firebaseEnabled) FirebaseAuth.getInstance() else null
    private var localGuest: AppUser? = null

    val isFirebaseEnabled: Boolean get() = firebaseEnabled

    val currentUser: AppUser?
        get() = auth?.currentUser?.let { AppUser(it.uid, it.email, it.isAnonymous) } ?: localGuest

    fun observeUser(): Flow<AppUser?> {
        val a = auth ?: return flowOf(localGuest)
        return callbackFlow {
            val listener = FirebaseAuth.AuthStateListener { fa ->
                trySend(fa.currentUser?.let { AppUser(it.uid, it.email, it.isAnonymous) })
            }
            a.addAuthStateListener(listener)
            awaitClose { a.removeAuthStateListener(listener) }
        }
    }

    suspend fun signIn(email: String, password: String): AppUser {
        val a = requireAuth()
        val user = a.signInWithEmailAndPassword(email.trim(), password).await().user!!
        return AppUser(user.uid, user.email, false)
    }

    suspend fun signUp(email: String, password: String): AppUser {
        val a = requireAuth()
        val user = a.createUserWithEmailAndPassword(email.trim(), password).await().user!!
        return AppUser(user.uid, user.email, false)
    }

    suspend fun signInAnonymously(): AppUser {
        val a = auth
        if (a == null) {
            return AppUser("local-guest", null, true).also { localGuest = it }
        }
        val user = a.signInAnonymously().await().user!!
        return AppUser(user.uid, null, true)
    }

    fun signOut() {
        auth?.signOut()
        localGuest = null
    }

    /** "Bearer <Firebase ID token>" sent to edge and cloud, verified server-side. */
    suspend fun authorizationHeader(): String? {
        val user = auth?.currentUser ?: return null
        return runCatching { user.getIdToken(false).await().token }.getOrNull()?.let { "Bearer $it" }
    }

    private fun requireAuth(): FirebaseAuth =
        auth ?: throw IllegalStateException("Firebase not configured: add app/google-services.json")
}
