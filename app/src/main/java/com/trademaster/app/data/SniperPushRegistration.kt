package com.trademaster.app.data

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import java.security.MessageDigest

object SniperPushRegistration {
    suspend fun register(uid: String) {
        val token = FirebaseMessaging.getInstance().token.await2()
        saveToken(uid, token)
    }

    fun saveToken(uid: String, token: String) {
        if (uid.isBlank() || token.isBlank()) return
        val id = MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(40)
        FirebaseFirestore.getInstance()
            .collection("users").document(uid)
            .collection("fcm_tokens").document(id)
            .set(mapOf("token" to token, "updated_at" to com.google.firebase.Timestamp.now()))
    }
}
