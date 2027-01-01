package com.trademaster.app.data

import com.google.firebase.firestore.FirebaseFirestore

data class SniperSettings(
    val goldEnabled: Boolean = true,
    val asianSessionEnabled: Boolean = true,
    val newsPaused: Boolean = false,
    val maxSignalsPerDay: Int = 10,
    val timezone: String = "Asia/Karachi",
)

object SniperSettingsStore {
    private val db get() = FirebaseFirestore.getInstance()

    suspend fun load(uid: String): SniperSettings {
        val ref = db.collection("sniper_settings").document(uid)
        val doc = ref.get().await2()
        if (!doc.exists()) {
            val defaults = SniperSettings()
            save(uid, defaults)
            return defaults
        }
        return SniperSettings(
            goldEnabled = doc.getBoolean("gold_enabled") ?: true,
            asianSessionEnabled = doc.getBoolean("asian_session_enabled") ?: true,
            newsPaused = doc.getBoolean("news_paused") ?: false,
            maxSignalsPerDay = (doc.getLong("max_signals_per_day") ?: 10L).toInt().coerceIn(1, 10),
            timezone = doc.getString("timezone") ?: "Asia/Karachi",
        )
    }

    suspend fun save(uid: String, settings: SniperSettings) {
        db.collection("sniper_settings").document(uid).set(
            mapOf(
                "gold_enabled" to settings.goldEnabled,
                "asian_session_enabled" to true,
                "news_paused" to settings.newsPaused,
                "max_signals_per_day" to settings.maxSignalsPerDay.coerceIn(1, 10),
                "timezone" to "Asia/Karachi",
                "updated_at" to com.google.firebase.Timestamp.now(),
            ),
        ).await2()
    }
}
