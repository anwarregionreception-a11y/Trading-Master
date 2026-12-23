package com.wifiknowledge.app.mobile_protection

import android.content.Context
import com.wifiknowledge.app.data.JsonFileStore
import com.wifiknowledge.app.data.toJsonArray
import com.wifiknowledge.app.domain.AlertDraft
import com.wifiknowledge.app.domain.AlertType
import com.wifiknowledge.app.notifications.AlertRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

private const val SESSION_TTL_MS = 5 * 60_000L
private const val PENDING_TTL_MS = 2 * 60_000L
private const val OFFLINE_AFTER_MS = 90_000L

class PairingRepository(ctx: Context, private val alerts: AlertRepository) {
  private val store = JsonFileStore(ctx, "child_devices")
  private val sessions = ConcurrentHashMap<String, PairingSession>()
  val pending = ConcurrentHashMap<String, PendingRequest>()

  private val _devices = MutableStateFlow(load())
  val devices: StateFlow<List<ChildDevice>> = _devices
  private val _pendingFlow = MutableStateFlow<List<PendingRequest>>(emptyList())
  val pendingFlow: StateFlow<List<PendingRequest>> = _pendingFlow

  private fun load(): List<ChildDevice> {
    val a = store.read()
    return (0 until a.length()).mapNotNull {
      runCatching {
        val o = a.getJSONObject(it)
        ChildDevice(o.getString("id"), o.getString("secret"), o.getString("nick"), o.getString("model"), o.getString("ver"),
          o.getLong("paired"), o.optLong("last"), o.optInt("batt", -1).takeIf { b -> b >= 0 }, false, null)
      }.getOrNull()
    }
  }

  private fun persist() = store.write(_devices.value.toJsonArray {
    JSONObject().put("id", it.deviceId).put("secret", it.secret).put("nick", it.nickname).put("model", it.model).put("ver", it.androidVersion)
      .put("paired", it.pairedAt).put("last", it.lastSeen).put("batt", it.batteryPercent ?: -1)
  })

  fun startSession(parentNickname: String): PairingSession {
    val now = System.currentTimeMillis()
    sessions.entries.removeIf { now - it.value.createdAt > SESSION_TTL_MS }
    val s = PairingSession(Codes.pairingId(), Codes.token(), Codes.sixDigit(), parentNickname, now, now + SESSION_TTL_MS)
    sessions[s.pairingId] = s
    return s
  }

  fun cancelSession(pairingId: String) { sessions.remove(pairingId) }

  /** Called by the local HTTP server when a child posts /pair/request. */
  @Synchronized
  fun onPairRequest(pairingId: String, token: String, model: String, ver: String, nickname: String): Result<String> {
    val s = sessions[pairingId] ?: return Result.failure(IllegalArgumentException("Unknown or expired pairing session"))
    val now = System.currentTimeMillis()
    if (now > s.expiresAt) { sessions.remove(pairingId); return Result.failure(IllegalArgumentException("Pairing code expired")) }
    if (s.used || s.token != token) return Result.failure(IllegalArgumentException("Invalid or already-used pairing token"))
    sessions[pairingId] = s.copy(used = true) // single-use: a second scan cannot reuse this QR
    val pollToken = Codes.token()
    pending[pairingId] = PendingRequest(pairingId, pollToken, model, ver, nickname, now)
    refreshPendingFlow()
    alerts.add(AlertDraft(AlertType.ACCESS, "Device wants to pair", "$model is asking to pair. Code shown should match: ${s.code}"))
    return Result.success(pollToken)
  }

  fun pollStatus(pairingId: String, pollToken: String): PendingRequest? {
    val p = pending[pairingId] ?: return null
    if (p.pollToken != pollToken) return null
    if (p.state == PendingState.WAITING && System.currentTimeMillis() - p.requestedAt > PENDING_TTL_MS) p.state = PendingState.EXPIRED
    return p
  }

  private fun refreshPendingFlow() { _pendingFlow.value = pending.values.filter { it.state == PendingState.WAITING }.sortedBy { it.requestedAt } }

  fun approve(pairingId: String) {
    val p = pending[pairingId] ?: return
    val id = Codes.deviceId(); val secret = Codes.token()
    p.issuedDeviceId = id; p.issuedSecret = secret; p.state = PendingState.APPROVED
    val now = System.currentTimeMillis()
    _devices.value = _devices.value + ChildDevice(id, secret, p.deviceNickname, p.deviceModel, p.androidVersion, now, now, null, true, null)
    persist(); refreshPendingFlow()
    alerts.add(AlertDraft(AlertType.ACCESS, "Device paired", "${p.deviceModel} is now paired and protected."))
  }

  fun reject(pairingId: String) { pending[pairingId]?.state = PendingState.REJECTED; refreshPendingFlow() }

  /** Called by the local server when a child posts /heartbeat. Returns false if the device was unlinked. */
  @Synchronized
  fun onHeartbeat(deviceId: String, secret: String, battery: Int?, ip: String?): Boolean {
    val d = _devices.value.firstOrNull { it.deviceId == deviceId } ?: return false
    if (d.secret != secret) return false
    val now = System.currentTimeMillis()
    _devices.value = _devices.value.map { if (it.deviceId == deviceId) it.copy(lastSeen = now, batteryPercent = battery ?: it.batteryPercent, online = true, ip = ip) else it }
    persist()
    return true
  }

  @Synchronized
  fun onUnpairRequest(deviceId: String, secret: String) {
    val d = _devices.value.firstOrNull { it.deviceId == deviceId } ?: return
    if (d.secret != secret) return
    _devices.value = _devices.value.filter { it.deviceId != deviceId }
    persist()
    alerts.add(AlertDraft(AlertType.ACCESS, "Device unpaired", "${d.nickname} unpaired itself."))
  }

  /** Call periodically from the parent service to flip stale devices offline. */
  @Synchronized
  fun checkOffline() {
    val now = System.currentTimeMillis()
    var changed = false
    _devices.value = _devices.value.map {
      if (it.online && now - it.lastSeen > OFFLINE_AFTER_MS) { changed = true; it.copy(online = false) } else it
    }
    if (changed) persist()
  }

  fun rename(deviceId: String, nickname: String) {
    _devices.value = _devices.value.map { if (it.deviceId == deviceId) it.copy(nickname = nickname) else it }
    persist()
  }

  fun unlink(deviceId: String) {
    val d = _devices.value.firstOrNull { it.deviceId == deviceId }
    _devices.value = _devices.value.filter { it.deviceId != deviceId }
    persist()
    if (d != null) alerts.add(AlertDraft(AlertType.ACCESS, "Device removed", "${d.nickname} was unlinked from Mobile Protection."))
  }
}
