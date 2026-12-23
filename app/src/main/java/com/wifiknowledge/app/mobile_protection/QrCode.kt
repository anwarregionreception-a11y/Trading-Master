package com.wifiknowledge.app.mobile_protection

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONObject

object QrCode {
  fun payload(session: PairingSession, ip: String, port: Int): String =
    JSONObject().put("v", 1).put("ip", ip).put("port", port).put("pid", session.pairingId)
      .put("tok", session.token).put("code", session.code).put("parent", session.parentNickname).toString()

  fun bitmap(text: String, size: Int = 600): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
    for (x in 0 until size) for (y in 0 until size) bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
    return bmp
  }
}
