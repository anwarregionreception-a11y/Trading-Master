package com.trademaster.app.data

import com.google.firebase.firestore.FirebaseFirestore

data class SniperSettings(
    val apiKey: String = "",
    val telegramToken: String = "",
    val telegramChatId: String = "",
    val goldEnabled: Boolean = true,
    val asianSessionEnabled: Boolean = true,
    val maxSignalsPerDay: Int = 10,
    val timezone: String = "Asia/Karachi",
)

object SniperSettingsStore {
    private val db get() = FirebaseFirestore.getInstance()

    suspend fun load(uid: String): SniperSettings {
        val doc = db.collection("sniper_settings").document(uid).get().await2()
        return SniperSettings(
            apiKey = doc.getString("api_key").orEmpty(),
            telegramToken = doc.getString("telegram_token").orEmpty(),
            telegramChatId = doc.getString("telegram_chat_id").orEmpty(),
            goldEnabled = doc.getBoolean("gold_enabled") ?: true,
            asianSessionEnabled = doc.getBoolean("asian_session_enabled") ?: true,
            maxSignalsPerDay = (doc.getLong("max_signals_per_day") ?: 10L).toInt().coerceIn(1, 10),
            timezone = doc.getString("timezone") ?: "Asia/Karachi",
        )
    }

    suspend fun save(uid: String, settings: SniperSettings) {
        db.collection("sniper_settings").document(uid).set(
            mapOf(
                "api_key" to settings.apiKey.trim(),
                "telegram_token" to settings.telegramToken.trim(),
                "telegram_chat_id" to settings.telegramChatId.trim(),
                "gold_enabled" to settings.goldEnabled,
                "asian_session_enabled" to settings.asianSessionEnabled,
                "max_signals_per_day" to settings.maxSignalsPerDay.coerceIn(1, 10),
                "timezone" to "Asia/Karachi",
                "updated_at" to com.google.firebase.Timestamp.now(),
            ),
        ).await2()
    }
}
