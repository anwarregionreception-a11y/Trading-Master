package com.wifiknowledge.app

import com.wifiknowledge.app.core.Perms
import com.wifiknowledge.app.diagnostics.HopKind
import com.wifiknowledge.app.diagnostics.PingParser
import com.wifiknowledge.app.domain.*
import com.wifiknowledge.app.reports.ReportBuilder
import org.junit.Assert.*
import org.junit.Test

class SignalMathTest {
  @Test fun labelsAndQuality() {
    assertEquals("Excellent", SignalMath.label(-45)); assertEquals("Good", SignalMath.label(-55))
    assertEquals("Fair", SignalMath.label(-65)); assertEquals("Weak", SignalMath.label(-80))
    assertEquals(100, SignalMath.quality(-30)); assertEquals(0, SignalMath.quality(-110)); assertEquals(60, SignalMath.quality(-70))
  }
  @Test fun channels() {
    assertEquals(1, SignalMath.channelOf(2412)); assertEquals(6, SignalMath.channelOf(2437)); assertEquals(14, SignalMath.channelOf(2484))
    assertEquals(36, SignalMath.channelOf(5180)); assertEquals(149, SignalMath.channelOf(5745)); assertEquals(1, SignalMath.channelOf(5955))
    assertNull(SignalMath.channelOf(1000)); assertEquals("5 GHz", SignalMath.band(5180))
  }
  @Test fun congestionCountsOverlap() {
    val others = listOf(2437 to -50, 2442 to -50, 2462 to -50)
    val c6 = SignalMath.congestion(2437, others)
    assertEquals(1, c6.sameChannel); assertEquals(1, c6.overlapping) // 2442 = ch7 overlaps, ch11 does not
    assertEquals(11, SignalMath.bestChannel24(listOf(2412 to -40, 2437 to -40)))
  }
  @Test fun stability() {
    assertEquals("Stable", SignalMath.stability(List(10) { -50 })!!.label)
    assertEquals("Unstable", SignalMath.stability(listOf(-40, -80, -40, -80, -40, -80))!!.label)
    assertNull(SignalMath.stability(listOf(-50, -51)))
  }
}

class SubnetTest {
  @Test fun basics() {
    assertEquals("192.168.1.0", Subnet.networkAddress("192.168.1.77", 24)); assertEquals("255.255.255.0", Subnet.mask(24))
    assertEquals(253, Subnet.hosts("192.168.1.77", 24).size)
    assertFalse(Subnet.hosts("192.168.1.77", 24).contains("192.168.1.77"))
    assertEquals(253, Subnet.hosts("10.0.5.9", 16).size) // larger networks are cut to the /24
    assertTrue(Subnet.isTruncated(16)); assertTrue(Subnet.hosts("10.0.0.1", 31).isEmpty())
    assertTrue(Subnet.isPrivate("172.20.1.1")); assertFalse(Subnet.isPrivate("8.8.8.8")); assertNull(Subnet.toInt("300.1.1.1"))
  }
}

class MacAndServiceTest {
  @Test fun mac() {
    assertNull(Mac.normalize("02:00:00:00:00:00")); assertEquals("B8:27:EB:00:11:22", Mac.normalize("b8-27-eb-00-11-22"))
    assertTrue(Mac.isRandomized("DA:A1:19:00:00:01")); assertFalse(Mac.isRandomized("B8:27:EB:00:11:22"))
    assertEquals("Raspberry Pi", Mac.vendor("b8:27:eb:00:11:22")); assertNull(Mac.vendor("DA:A1:19:00:00:01"))
  }
  @Test fun typeEstimate() {
    assertEquals(DeviceType.ROUTER, ServiceGuess.estimateType(true, emptyList(), emptyList(), null, null).first)
    assertEquals(DeviceType.PRINTER, ServiceGuess.estimateType(false, listOf(9100), emptyList(), null, null).first)
    val u = ServiceGuess.estimateType(false, emptyList(), emptyList(), null, null)
    assertEquals(DeviceType.UNKNOWN, u.first); assertEquals(Confidence.LOW, u.second)
  }
}

class DeviceMergeTest {
  private fun host(ip: String, mac: String? = null, ports: List<Int> = emptyList()) = DiscoveredHost(ip, mac, null, ports, emptyList(), 5, setOf("ICMP ping"))

  @Test fun newDeviceThenGoneOnlyAfterTwoMisses() {
    val a = DeviceMerge.merge(emptyList(), listOf(host("192.168.1.1"), host("192.168.1.20")), "192.168.1.1", 1000)
    assertEquals(2, a.newDevices.size); assertTrue(a.records.first { it.ip == "192.168.1.1" }.isGateway)
    val b = DeviceMerge.merge(a.records, listOf(host("192.168.1.1")), "192.168.1.1", 2000)
    assertTrue(b.gone.isEmpty()); assertTrue(b.records.first { it.ip == "192.168.1.20" }.online)
    val c = DeviceMerge.merge(b.records, listOf(host("192.168.1.1")), "192.168.1.1", 3000)
    assertEquals(1, c.gone.size); assertFalse(c.records.first { it.ip == "192.168.1.20" }.online)
    val d = DeviceMerge.merge(c.records, listOf(host("192.168.1.1")), "192.168.1.1", 4000)
    assertTrue(d.gone.isEmpty()) // only reported once
  }
  @Test fun keepsFirstSeenAndUserData() {
    val a = DeviceMerge.merge(emptyList(), listOf(host("10.0.0.5")), null, 1000).records
    val named = a.map { it.copy(customName = "TV", trust = Trust.TRUSTED) }
    val b = DeviceMerge.merge(named, listOf(host("10.0.0.5", ports = listOf(80))), null, 5000).records.single()
    assertEquals(1000, b.firstSeen); assertEquals(5000, b.lastSeen); assertEquals("TV", b.customName); assertEquals(Trust.TRUSTED, b.trust)
    assertEquals(2, b.history.size)
  }
  @Test fun macUpgradesIpKey() {
    val a = DeviceMerge.merge(emptyList(), listOf(host("10.0.0.5")), null, 1).records
    val b = DeviceMerge.merge(a, listOf(host("10.0.0.5", "B8:27:EB:00:11:22")), null, 2)
    assertEquals(1, b.records.size); assertEquals("mac:B8:27:EB:00:11:22", b.records[0].key); assertTrue(b.newDevices.isEmpty())
  }
}

class SecurityTest {
  private fun input(sec: String?, extra: (SecurityInput) -> SecurityInput = { it }) =
    extra(SecurityInput(sec?.let { SecurityEvaluator.parseCapabilities(it) }, emptyList(), 0, emptyList(), false, false, true))

  @Test fun parse() {
    assertEquals(SecurityType.WPA3, SecurityEvaluator.parseCapabilities("[RSN-SAE-CCMP][ESS]").type)
    assertEquals(SecurityType.WPA2_WPA3, SecurityEvaluator.parseCapabilities("[RSN-PSK-CCMP+SAE-CCMP][ESS]").type)
    assertEquals(SecurityType.WPA2, SecurityEvaluator.parseCapabilities("[WPA2-PSK-CCMP][ESS][WPS]").type)
    assertTrue(SecurityEvaluator.parseCapabilities("[WPA2-PSK-CCMP][ESS][WPS]").wps)
    assertEquals(SecurityType.OPEN, SecurityEvaluator.parseCapabilities("[ESS]").type)
    assertEquals(SecurityType.WEP, SecurityEvaluator.parseCapabilities("[WEP][ESS]").type)
    assertTrue(SecurityEvaluator.parseCapabilities("[WPA2-PSK-TKIP][ESS]").tkipOnly)
  }
  @Test fun scoring() {
    assertEquals(100, SecurityEvaluator.evaluate(input("[RSN-SAE-CCMP][ESS]")).score)
    assertEquals(60, SecurityEvaluator.evaluate(input("[ESS]")).score)
    val r = SecurityEvaluator.evaluate(input("[WPA2-PSK-CCMP][ESS]") { it.copy(gatewayChanged = true, dnsChanged = true) })
    assertEquals(75, r.score); assertEquals("B", r.grade)
    assertEquals(100, SecurityEvaluator.evaluate(input(null)).score) // unknown is never punished
  }
  @Test fun unknownDeviceIsNotMalicious() {
    val r = SecurityEvaluator.evaluate(input("[RSN-SAE-CCMP][ESS]") { it.copy(unreviewedDevices = 3) })
    assertEquals(94, r.score)
    assertTrue(r.findings.none { it.title.contains("malicious", true) })
  }
  @Test fun risky() {
    val x = SecurityEvaluator.assessPorts("10.0.0.2", "cam", listOf(23, 80), false)
    assertEquals(1, x.size); assertEquals(Severity.HIGH, x[0].severity)
    assertEquals(2, SecurityEvaluator.assessPorts("10.0.0.1", "router", listOf(80), true).size + 1)
  }
}

class BaselineCheckTest {
  private fun snap(ssid: String, gw: String, dns: List<String>) = NetworkSnapshot(connected = true, ssid = ssid, gatewayIp = gw, dns = dns)
  @Test fun detectsChanges() {
    val known = Baseline("Home", "192.168.1.1", listOf("192.168.1.1"))
    assertTrue(BaselineCheck.compare("Home", known, snap("Home", "192.168.1.1", listOf("192.168.1.1"))).isEmpty())
    assertEquals(AlertType.GATEWAY_CHANGED, BaselineCheck.compare("Home", known, snap("Home", "192.168.1.254", listOf("192.168.1.1"))).single().type)
    assertEquals(AlertType.DNS_CHANGED, BaselineCheck.compare("Home", known, snap("Home", "192.168.1.1", listOf("6.6.6.6"))).single().type)
    assertEquals(AlertType.WIFI_CHANGED, BaselineCheck.compare("Cafe", known, snap("Home", "192.168.1.1", listOf("192.168.1.1"))).single().type)
    assertTrue(BaselineCheck.compare(null, null, snap("New", "1.1.1.1", emptyList())).isEmpty())
  }
}

class PingParserTest {
  @Test fun parsesSummary() {
    val out = "PING 8.8.8.8\n64 bytes from 8.8.8.8: icmp_seq=1 ttl=117 time=12.3 ms\n64 bytes from 8.8.8.8: icmp_seq=2 ttl=117 time=14.1 ms\n\n--- 8.8.8.8 ping statistics ---\n4 packets transmitted, 2 received, 50% packet loss, time 3004ms\nrtt min/avg/max/mdev = 12.300/13.200/14.100/0.900 ms\n"
    val s = PingParser.parse(out)
    assertEquals(4, s.sent); assertEquals(2, s.received); assertEquals(50.0, s.lossPercent, 0.01); assertEquals(13.2, s.avgMs!!, 0.001)
    assertEquals(1.8, s.jitterMs!!, 0.001)
  }
  @Test fun hops() {
    assertEquals(HopKind.TTL_EXCEEDED, PingParser.parseHop(1, "From 192.168.1.1 icmp_seq=1 Time to live exceeded").kind)
    assertEquals("192.168.1.1", PingParser.parseHop(1, "From 192.168.1.1 icmp_seq=1 Time to live exceeded").ip)
    assertEquals(HopKind.REACHED, PingParser.parseHop(5, "64 bytes from 1.1.1.1: icmp_seq=1 ttl=57 time=9.5 ms").kind)
    assertEquals(HopKind.NONE, PingParser.parseHop(2, "").kind)
  }
}

class ReportAndPermTest {
  @Test fun csvEscapesAndBlocksFormulas() {
    assertEquals("\"a,b\"", ReportBuilder.csvCell("a,b")); assertEquals("\"say \"\"hi\"\"\"", ReportBuilder.csvCell("say \"hi\""))
    assertEquals("'=SUM(A1)", ReportBuilder.csvCell("=SUM(A1)"))
  }
  @Test fun wrapKeepsAllText() {
    val s = "word ".repeat(60).trim()
    assertEquals(s.replace(" ", ""), ReportBuilder.wrap(s, 40).joinToString("").replace(" ", ""))
    assertTrue(ReportBuilder.wrap(s, 40).all { it.length <= 43 })
  }
  @Test fun permissionsPerVersion() {
    assertEquals(1, Perms.required(29).size); assertEquals(2, Perms.required(33).size)
    assertTrue(Perms.required(34).contains("android.permission.POST_NOTIFICATIONS")); assertFalse(Perms.required(30).contains("android.permission.POST_NOTIFICATIONS"))
  }
}
