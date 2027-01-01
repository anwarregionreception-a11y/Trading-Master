package com.trademaster.app.data

import com.google.firebase.firestore.FirebaseFirestore
import com.trademaster.app.data.await2

data class SniperSignalRecord(
    val id: String,
    val pair: String,
    val timeframe: String,
    val direction: String,
    val entry: Double,
    val stopLoss: Double,
    val tp1: Double,
    val tp2: Double,
    val status: String,
    val createdAtMillis: Long,
)

object SniperSignalStore {
    private val db get() = FirebaseFirestore.getInstance()

    suspend fun load(uid: String): List<SniperSignalRecord> {
        val snapshot = db.collection("sniper_signals")
            .whereEqualTo("user_id", uid)
            .limit(100)
            .get()
            .await2()
        return snapshot.documents.mapNotNull { doc ->
            val d = doc.data ?: return@mapNotNull null
            fun number(key: String): Double? = (d[key] as? Number)?.toDouble()
            val entry = number("entry") ?: return@mapNotNull null
            val stopLoss = number("stopLoss") ?: return@mapNotNull null
            val tp1 = number("tp1") ?: return@mapNotNull null
            val tp2 = number("tp2") ?: return@mapNotNull null
            val pair = d["pair"] as? String ?: return@mapNotNull null
            val timeframe = d["timeframe"] as? String ?: return@mapNotNull null
            val direction = d["direction"] as? String ?: return@mapNotNull null
            val created = doc.getTimestamp("created_at")?.toDate()?.time ?: 0L
            SniperSignalRecord(
                id = doc.id,
                pair = pair,
                timeframe = timeframe,
                direction = direction,
                entry = entry,
                stopLoss = stopLoss,
                tp1 = tp1,
                tp2 = tp2,
                status = d["status"] as? String ?: "OPEN",
                createdAtMillis = created,
            )
        }.sortedByDescending { it.createdAtMillis }
    }
}
