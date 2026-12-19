package com.trademaster.app.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.Timestamp

data class UserInfo(val uid: String, val username: String, val owner: Boolean, val expiresAt: Long?)

class AuthException(message: String) : Exception(message)

/**
 * Login only works for IDs the owner created. The check is done twice:
 * here in the app, and by the Firestore rules (an account without an active "users" record gets no data).
 */
object Auth {
    private val usernameRule = Regex("^[A-Za-z0-9._-]{3,24}$")
    private val emailRule = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    fun emailFor(username: String) = username.trim().lowercase() + "@trademaster.app"

    suspend fun login(username: String, password: String): UserInfo {
        val u = username.trim()
        val isEmail = u.contains("@")
        if (isEmail) {
            if (!emailRule.matches(u)) throw AuthException("Enter your ID or a valid email")
        } else if (!usernameRule.matches(u)) throw AuthException("ID must be 3-24 letters, digits or . _ -")
        if (password.isEmpty()) throw AuthException("Enter the password")
        try {
            FirebaseAuth.getInstance().signInWithEmailAndPassword(if (isEmail) u.lowercase() else emailFor(u), password).await2()
            return check()
        } catch (e: AuthException) {
            throw e
        } catch (e: IllegalStateException) {
            throw AuthException("The server connection is not set up yet (google-services.json is missing).")
        } catch (e: Exception) {
            val m = e.message.orEmpty().lowercase()
            throw AuthException(
                when {
                    "network" in m || "timeout" in m || "unable to resolve" in m -> "No internet connection"
                    "password" in m || "credential" in m || "no user record" in m || "malformed" in m || "invalid" in m -> "Wrong ID or password"
                    "blocked" in m || "too many" in m -> "Too many tries. Wait a few minutes"
                    else -> "Login failed"
                },
            )
        }
    }

    /** Called on app start: is the saved login still valid (not expired, not disabled)? */
    suspend fun restore(): UserInfo? = try {
        if (FirebaseAuth.getInstance().currentUser == null) null else check()
    } catch (e: Exception) {
        null
    }

    /** For a running app: a message if the ID was switched off or ran out, otherwise null (also null when offline). */
    suspend fun recheck(): String? = try {
        check()
        null
    } catch (e: AuthException) {
        e.message
    } catch (e: Exception) {
        null
    }

    fun logout() {
        try { FirebaseAuth.getInstance().signOut() } catch (_: Exception) { }
    }

    private suspend fun check(): UserInfo {
        val auth = FirebaseAuth.getInstance()
        val uid = auth.currentUser?.uid ?: throw AuthException("Not signed in")
        val doc = FirebaseFirestore.getInstance().collection("users").document(uid).get().await2()
        if (!doc.exists()) {
            auth.signOut()
            throw AuthException("This ID is not active. Ask the owner.")
        }
        val owner = doc.getString("role") == "owner"
        val expires = (doc.get("expiresAt") as? Timestamp)?.toDate()?.time
        if (!owner) {
            if (doc.getBoolean("disabled") == true) {
                auth.signOut()
                throw AuthException("This ID is switched off by the owner.")
            }
            if (expires != null && expires <= System.currentTimeMillis()) {
                auth.signOut()
                throw AuthException("This ID has expired. Ask the owner to renew it.")
            }
        }
        return UserInfo(uid, doc.getString("username") ?: "user", owner, expires)
    }
}
