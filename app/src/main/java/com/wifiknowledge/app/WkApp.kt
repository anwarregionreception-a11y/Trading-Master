package com.wifiknowledge.app

import android.app.Application
import com.wifiknowledge.app.notifications.Notifier
import kotlinx.coroutines.launch

class WkApp : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    Notifier.createChannel(this)
    container = AppContainer(this)
    container.scope.launch {
      container.prune()
      container.access.recover() // finish restorations that were pending when the app or phone restarted
    }
    container.applyScanSchedule()
  }
}
