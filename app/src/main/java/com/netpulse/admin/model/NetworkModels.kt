package com.netpulse.admin.model

enum class WifiBand(val label: String) {
    GHZ_2_4("2.4 GHz"),
    GHZ_5("5 GHz"),
    GHZ_6("6 GHz")
}

data class ActiveLinkInfo(
    val connected: Boolean = false,
    val transportLabel: String = "Offline",
    val isWifi: Boolean = false,
    val isVpn: Boolean = false,
    val isMetered: Boolean = false,
    val ssid: String = "—",
    val bssid: String = "—",
    val rssiDbm: Int? = null,
    val linkSpeedMbps: Int? = null,
    val frequencyMhz: Int? = null,
    val channel: Int? = null,
    val band: WifiBand? = null,
    val wifiStandard: String = "—",
    val localIpv4: String = "—",
    val prefixLength: Int? = null,
    val localIpv6: String = "—",
    val gateway: String = "—",
    val dnsServers: List<String> = emptyList(),
    val dhcpServer: String = "—",
    val mtu: Int? = null,
    val interfaceName: String = "—",
    val locationPermissionGranted: Boolean = false,
    val subnetCidr: String = "192.168.1.0/24"
)

data class WifiApInfo(
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val channel: Int,
    val band: WifiBand,
    val channelWidthMhz: Int,
    val security: String,
    val standardLabel: String,
    val capabilities: String
)

data class ChannelRecommendation(
    val channel: Int,
    val interferenceScore: Double,
    val apCount: Int,
    val qualityLabel: String
)

enum class SpeedTestPhase(val label: String) {
    IDLE("Ready"),
    LATENCY("Measuring Latency"),
    DOWNLOAD("Testing Download"),
    UPLOAD("Testing Upload"),
    COMPLETE("Complete"),
    ERROR("Error")
}

data class SpeedTestResult(
    val id: Long = System.currentTimeMillis(),
    val timestampLabel: String,
    val serverLabel: String,
    val pingMs: Double,
    val jitterMs: Double,
    val loadedPingMs: Double,
    val bufferbloatGrade: String,
    val downloadMbps: Double,
    val uploadMbps: Double
)

data class PingSample(
    val seq: Int,
    val success: Boolean,
    val rttMs: Double?,
    val ttl: Int?,
    val message: String
)

data class PingStats(
    val sent: Int = 0,
    val received: Int = 0,
    val lossPercent: Double = 0.0,
    val minMs: Double? = null,
    val avgMs: Double? = null,
    val maxMs: Double? = null,
    val jitterMs: Double? = null
)

data class TracerouteHop(
    val ttl: Int,
    val ip: String,
    val hostname: String,
    val rttMs: Double?,
    val timedOut: Boolean,
    val reachedDestination: Boolean
)

data class PortScanResult(
    val port: Int,
    val service: String,
    val open: Boolean,
    val latencyMs: Long,
    val banner: String
)

data class LanHost(
    val ip: String,
    val hostname: String,
    val rttMs: Long,
    val openPorts: List<Int>,
    val isGateway: Boolean,
    val isSelf: Boolean
)

data class DnsRecord(
    val name: String,
    val type: String,
    val ttl: Int,
    val data: String,
    val source: String
)

data class SubnetSplit(
    val cidr: String,
    val network: String,
    val broadcast: String,
    val firstUsable: String,
    val lastUsable: String,
    val usableHosts: Long
)

data class CidrResult(
    val valid: Boolean,
    val input: String,
    val normalizedCidr: String = "",
    val networkAddress: String = "",
    val broadcastAddress: String = "",
    val subnetMask: String = "",
    val wildcardMask: String = "",
    val binaryMask: String = "",
    val firstUsable: String = "",
    val lastUsable: String = "",
    val totalAddresses: Long = 0L,
    val usableHosts: Long = 0L,
    val ipClass: String = "",
    val addressType: String = "",
    val splits: List<SubnetSplit> = emptyList(),
    val error: String = ""
)

data class TransferEstimate(
    val effectiveMbps: Double,
    val durationSeconds: Double,
    val formattedDuration: String
)
