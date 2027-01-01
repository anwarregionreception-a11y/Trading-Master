package com.trademaster.app.alerts

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.trademaster.app.data.SniperPushRegistration

class SniperMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        SniperPushRegistration.saveToken(uid, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val symbol = data["symbol"] ?: data["pair"] ?: "SNIPER"
        val title = message.notification?.title ?: data["title"] ?: "SNIPER TRADING SIGNAL"
        val body = message.notification?.body ?: data["body"] ?: "A new 5/5 paper signal is available."
        val side = data["direction"]
        Notifier.signal(this, AlertEvent(symbol, title, body, side))
    }
}
