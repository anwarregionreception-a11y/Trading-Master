package com.trademaster.app.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Date

data class ManagedUser(val uid: String, val username: String, val role: String, val disabled: Boolean, val expiresAt: Long?) {
    val owner get() = role == "owner"
    fun expired(now: Long = System.currentTimeMillis()) = expiresAt != null && expiresAt <= now
}

/** Owner tools. The Firestore rules only let the owner's account write the "users" records. */
object Admin {
    private val db get() = FirebaseFirestore.getInstance()
    private val idRule = Regex("^[A-Za-z0-9._-]{3,24}$")
    const val DAY = 24L * 60 * 60 * 1000

    suspend fun list(): List<ManagedUser> =
        db.collection("users").get().await2().documents.map { d ->
            ManagedUser(
                uid = d.id,
                username = d.getString("username") ?: "?",
                role = d.getString("role") ?: "user",
                disabled = d.getBoolean("disabled") == true,
                expiresAt = (d.get("expiresAt") as? Timestamp)?.toDate()?.time,
            )
        }.sortedWith(compareByDescending<ManagedUser> { it.owner }.thenBy { it.username.lowercase() })

    /**
     * Makes a new login. A second Firebase app instance is used so the owner stays signed in.
     * [days] null means no time limit.
     */
    suspend fun create(context: Context, username: String, password: String, days: Int?) {
        val u = username.trim()
        if (!idRule.matches(u)) throw AuthException("ID must be 3-24 letters, digits or . _ -")
        if (password.length < 6) throw AuthException("Password must be at least 6 characters")
        val primary = FirebaseApp.getInstance()
        val secondary = try {
            FirebaseApp.getInstance("admin")
        } catch (e: IllegalStateException) {
            FirebaseApp.initializeApp(context.applicationContext, primary.options, "admin")
        }
        val auth2 = FirebaseAuth.getInstance(secondary)
        val uid = try {
            auth2.createUserWithEmailAndPassword(Auth.emailFor(u), password).await2().user?.uid
                ?: throw AuthException("Could not create the account")
        } catch (e: AuthException) {
            throw e
        } catch (e: Exception) {
            val m = e.message.orEmpty().lowercase()
            throw AuthException(if ("already" in m) "This ID already exists. Use another ID." else if ("network" in m) "No internet connection" else "Could not create the account")
        } finally {
            auth2.signOut()
        }
        val data = hashMapOf<String, Any?>(
            "username" to u,
            "role" to "user",
            "disabled" to false,
            "expiresAt" to days?.let { Timestamp(Date(System.currentTimeMillis() + it * DAY)) },
            "createdAt" to Timestamp.now(),
        )
        db.collection("users").document(uid).set(data).await2()
    }

    suspend fun setDisabled(uid: String, disabled: Boolean) {
        db.collection("users").document(uid).update("disabled", disabled).await2()
    }

    /** Adds time. If the ID already ran out, the new time counts from today. */
    suspend fun extend(user: ManagedUser, days: Int) {
        val base = maxOf(System.currentTimeMillis(), user.expiresAt ?: System.currentTimeMillis())
        db.collection("users").document(user.uid).update("expiresAt", Timestamp(Date(base + days * DAY))).await2()
    }

    suspend fun removeLimit(uid: String) {
        db.collection("users").document(uid).update("expiresAt", null).await2()
    }
}
