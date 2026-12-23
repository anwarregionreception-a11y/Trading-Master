package com.wifiknowledge.app.mobile_protection

import android.content.Context
import com.wifiknowledge.app.notifications.AlertRepository

class MobileProtectionContainer(ctx: Context, alerts: AlertRepository) {
  val repo = PairingRepository(ctx, alerts)
  val server = LocalPairingServer(repo)
}
