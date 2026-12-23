package com.wifiknowledge.app.mobile_protection

import java.security.SecureRandom

object Codes {
  private val rnd = SecureRandom()

  fun token(): String {
    val b = ByteArray(24)
    rnd.nextBytes(b)
    return b.joinToString("") { "%02x".format(it) }
  }

  fun pairingId(): String = token().take(16)
  fun deviceId(): String = "child-" + token().take(20)

  /** 6-digit code the parent reads aloud/shows so the child can confirm the QR was not swapped. */
  fun sixDigit(): String = (100000 + rnd.nextInt(900000)).toString()
}
