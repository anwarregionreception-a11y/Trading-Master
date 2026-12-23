package com.wifiknowledge.app

import com.wifiknowledge.app.mobile_protection.Codes
import org.junit.Assert.*
import org.junit.Test

class CodesTest {
  @Test fun tokensAreUniqueAndWellFormed() {
    val a = Codes.token(); val b = Codes.token()
    assertNotEquals(a, b); assertEquals(48, a.length); assertTrue(a.all { it.isDigit() || it in 'a'..'f' })
  }
  @Test fun sixDigitCodeInRange() {
    repeat(50) { val c = Codes.sixDigit(); assertEquals(6, c.length); assertTrue(c.toInt() in 100000..999999) }
  }
  @Test fun deviceIdHasPrefix() { assertTrue(Codes.deviceId().startsWith("child-")) }
  @Test fun pairingIdLength() { assertEquals(16, Codes.pairingId().length) }
}
