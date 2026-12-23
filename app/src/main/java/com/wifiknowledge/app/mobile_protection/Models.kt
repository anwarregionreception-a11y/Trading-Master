package com.wifiknowledge.app.mobile_protection

/**
 * LOCAL MODE: Parent and child talk directly over the home Wi-Fi (plain HTTP, no internet, no cloud).
 * This only works while both phones share the same Wi-Fi network and the Parent app's Mobile Protection
 * service is running. There is no Firebase backend yet, so pairing does not survive the Parent app being
 * killed, and nothing here works over mobile data or a different network. See docs/MOBILE_PROTECTION.md.
 */

data class PairingSession(
  val pairingId: String,
  val token: String,
  val code: String,
  val parentNickname: String,
  val createdAt: Long,
  val expiresAt: Long,
  val used: Boolean = false,
)

enum class PendingState { WAITING, APPROVED, REJECTED, EXPIRED }

data class PendingRequest(
  val pairingId: String,
  val pollToken: String,
  val deviceModel: String,
  val androidVersion: String,
  val deviceNickname: String,
  val requestedAt: Long,
  var state: PendingState = PendingState.WAITING,
  var issuedDeviceId: String? = null,
  var issuedSecret: String? = null,
)

data class ChildDevice(
  val deviceId: String,
  val secret: String,
  val nickname: String,
  val model: String,
  val androidVersion: String,
  val pairedAt: Long,
  val lastSeen: Long,
  val batteryPercent: Int?,
  val online: Boolean,
  val ip: String?,
)

object PortRange {
  const val DEFAULT = 8743
}
