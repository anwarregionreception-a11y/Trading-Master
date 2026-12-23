package com.wifiknowledge.services

import android.app.Application
import com.wifiknowledge.services.data.ChildStore
import com.wifiknowledge.services.net.ParentClient

class ServicesApp : Application() {
  val store by lazy { ChildStore(this) }
  val client by lazy { ParentClient() }
}
