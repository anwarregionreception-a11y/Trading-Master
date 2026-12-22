package com.wifiknowledge.app.device_control

enum class IntegrationKind { NONE, DOCUMENTED_API, SIMULATED }

const val UNSUPPORTED_MESSAGE = "Your router does not support access control through this app."

class UnsupportedRouterException : Exception(UNSUPPORTED_MESSAGE)

/**
 * A router (or network-management system) that the owner has authorised this app to talk to through its
 * official, documented API. Android's own Wi-Fi APIs cannot block another device, so without an
 * implementation of this interface Device Access Control is unavailable.
 */
interface RouterIntegration {
  val id: String
  val displayName: String
  val kind: IntegrationKind

  /** Blocks internet traffic of [ip]. Returns a handle that [unblock] needs later. */
  suspend fun block(ip: String, mac: String?, label: String): Result<String>

  suspend fun unblock(handle: String): Result<Unit>
}

class NoRouterIntegration : RouterIntegration {
  override val id = "none"
  override val displayName = "None configured"
  override val kind = IntegrationKind.NONE
  override suspend fun block(ip: String, mac: String?, label: String): Result<String> = Result.failure(UnsupportedRouterException())
  override suspend fun unblock(handle: String): Result<Unit> = Result.failure(UnsupportedRouterException())
}

/** SIMULATED: does nothing to any network. Lets you try the pause/resume flow and timers. */
class DemoRouter : RouterIntegration {
  override val id = "demo"
  override val displayName = "Demo (simulated - no real router)"
  override val kind = IntegrationKind.SIMULATED
  override suspend fun block(ip: String, mac: String?, label: String): Result<String> = Result.success("demo-$ip")
  override suspend fun unblock(handle: String): Result<Unit> = Result.success(Unit)
}
