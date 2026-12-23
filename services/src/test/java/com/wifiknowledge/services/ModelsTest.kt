package com.wifiknowledge.services

import com.wifiknowledge.services.data.PairingQrCodec
import org.junit.Assert.*
import org.junit.Test

class PairingQrCodecTest {
  @Test fun parsesValidPayload() {
    val q = PairingQrCodec.parse("""{"v":1,"ip":"192.168.1.5","port":8743,"pid":"abc","tok":"xyz","code":"123456","parent":"Dad"}""")
    assertNotNull(q); assertEquals("192.168.1.5", q!!.ip); assertEquals(8743, q.port); assertEquals("123456", q.code); assertEquals("Dad", q.parentNickname)
  }
  @Test fun rejectsGarbage() {
    assertNull(PairingQrCodec.parse("not json"))
    assertNull(PairingQrCodec.parse("""{"ip":"1.2.3.4"}""")) // missing required fields
  }
}
