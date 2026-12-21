package com.netpulse.admin.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.netpulse.admin.model.ActiveLinkInfo
import com.netpulse.admin.model.ChannelRecommendation
import com.netpulse.admin.model.WifiApInfo
import com.netpulse.admin.model.WifiBand
import java.net.Inet4Address
import java.net.Inet6Address
import kotlin.math.pow

class NetworkInfoProvider(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    fun hasWifiLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val nearbyOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return fine || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && nearbyOk && fine)
    }

    @Suppress("DEPRECATION")
    fun getActiveLinkInfo(): ActiveLinkInfo {
        val permOk = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val network = connectivityManager.activeNetwork
            ?: return ActiveLinkInfo(connected = false, locationPermissionGranted = permOk)
        val caps = connectivityManager.getNetworkCapabilities(network)
            ?: return ActiveLinkInfo(connected = false, locationPermissionGranted = permOk)
        val props = connectivityManager.getLinkProperties(network)

        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        val isEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        val isCell = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val isVpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        val isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

        val transportLabel = when {
            isWifi -> "Wi-Fi"
            isEthernet -> "Ethernet"
            isCell -> "Cellular"
            isVpn -> "VPN"
            else -> "Connected"
        }

        var ipv4 = "—"
        var prefixLen: Int? = null
        var ipv6 = "—"
        props?.linkAddresses?.forEach { la ->
            val addr = la.address
            if (addr is Inet4Address && ipv4 == "—") {
                ipv4 = addr.hostAddress ?: "—"
                prefixLen = la.prefixLength
            } else if (addr is Inet6Address && !addr.isLinkLocalAddress && ipv6 == "—") {
                ipv6 = addr.hostAddress ?: "—"
            }
        }

        val gateway = props?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress
            ?: props?.routes?.firstOrNull { it.gateway is Inet4Address }?.gateway?.hostAddress
            ?: "—"

        val dnsServers = props?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList()

        val dhcpServer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            props?.dhcpServerAddress?.hostAddress ?: "—"
        } else {
            val rawDhcp = wifiManager?.dhcpInfo?.serverAddress ?: 0
            if (rawDhcp != 0) intToIpv4LittleEndian(rawDhcp) else "—"
        }

        val mtu = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            props?.mtu?.takeIf { it > 0 }
        } else {
            null
        }

        val wifiInfo: WifiInfo? = if (isWifi) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (caps.transportInfo as? WifiInfo) ?: wifiManager?.connectionInfo
            } else {
                wifiManager?.connectionInfo
            }
        } else {
            null
        }

        val rawSsid = wifiInfo?.ssid?.trim('"').orEmpty()
        val ssid = when {
            !isWifi -> "—"
            rawSsid.isBlank() || rawSsid == "<unknown ssid>" -> {
                if (!permOk) "Location perm required" else "Hidden / Unavailable"
            }
            else -> rawSsid
        }
        val bssid = wifiInfo?.bssid?.takeIf { it != "02:00:00:00:00:00" && it.isNotBlank() } ?: "—"
        val freq = wifiInfo?.frequency?.takeIf { it > 0 }
        val rssi = wifiInfo?.rssi?.takeIf { it in -126..0 }
        val linkSpeed = wifiInfo?.linkSpeed?.takeIf { it > 0 }
        val band = freq?.let { frequencyToBand(it) }
        val channel = freq?.let { frequencyToChannel(it) }
        val wifiStd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiInfo != null) {
            wifiStandardLabel(wifiInfo.wifiStandard)
        } else if (isWifi) {
            "Wi-Fi"
        } else {
            "—"
        }

        val subnetBase = if (ipv4 != "—") {
            val oct = ipv4.split(".")
            if (oct.size == 4) "${oct[0]}.${oct[1]}.${oct[2]}.0/24" else "192.168.1.0/24"
        } else {
            "192.168.1.0/24"
        }

        return ActiveLinkInfo(
            connected = true,
            transportLabel = transportLabel,
            isWifi = isWifi,
            isVpn = isVpn,
            isMetered = isMetered,
            ssid = ssid,
            bssid = bssid,
            rssiDbm = rssi,
            linkSpeedMbps = linkSpeed,
            frequencyMhz = freq,
            channel = channel,
            band = band,
            wifiStandard = wifiStd,
            localIpv4 = ipv4,
            prefixLength = prefixLen,
            localIpv6 = ipv6,
            gateway = gateway,
            dnsServers = dnsServers,
            dhcpServer = dhcpServer,
            mtu = mtu,
            interfaceName = props?.interfaceName ?: "—",
            locationPermissionGranted = permOk,
            subnetCidr = subnetBase
        )
    }

    @Suppress("DEPRECATION")
    fun triggerWifiScan(): Boolean {
        val mgr = wifiManager ?: return false
        return try {
            mgr.startScan()
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    fun getWifiScanResults(): List<WifiApInfo> {
        val mgr = wifiManager ?: return emptyList()
        val results: List<ScanResult> = try {
            mgr.scanResults ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
        return results.map { sr ->
            val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                sr.wifiSsid?.toString()?.trim('"').orEmpty().ifBlank { "<Hidden SSID>" }
            } else {
                sr.SSID.orEmpty().ifBlank { "<Hidden SSID>" }
            }
            val freq = sr.frequency
            val band = frequencyToBand(freq)
            val widthMhz = when (sr.channelWidth) {
                ScanResult.CHANNEL_WIDTH_20MHZ -> 20
                ScanResult.CHANNEL_WIDTH_40MHZ -> 40
                ScanResult.CHANNEL_WIDTH_80MHZ -> 80
                ScanResult.CHANNEL_WIDTH_160MHZ -> 160
                ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
                5 -> 320 // CHANNEL_WIDTH_320MHZ on API 33+
                else -> 20
            }
            val std = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                wifiStandardLabel(sr.wifiStandard)
            } else {
                band.label
            }
            WifiApInfo(
                ssid = ssid,
                bssid = sr.BSSID.orEmpty(),
                rssiDbm = sr.level,
                frequencyMhz = freq,
                channel = frequencyToChannel(freq),
                band = band,
                channelWidthMhz = widthMhz,
                security = parseSecurity(sr.capabilities.orEmpty()),
                standardLabel = std,
                capabilities = sr.capabilities.orEmpty()
            )
        }.sortedByDescending { it.rssiDbm }
    }

    fun recommendBestChannels(aps: List<WifiApInfo>, band: WifiBand): List<ChannelRecommendation> {
        val candidates = when (band) {
            WifiBand.GHZ_2_4 -> listOf(1, 6, 11)
            WifiBand.GHZ_5 -> listOf(36, 40, 44, 48, 149, 153, 157, 161)
            WifiBand.GHZ_6 -> listOf(1, 5, 9, 13, 17, 21, 33, 37)
        }
        val bandAps = aps.filter { it.band == band }
        return candidates.map { ch ->
            var interference = 0.0
            var count = 0
            bandAps.forEach { ap ->
                val dist = kotlin.math.abs(ap.channel - ch)
                val overlapRange = when (band) {
                    WifiBand.GHZ_2_4 -> if (ap.channelWidthMhz >= 40) 6 else 4
                    WifiBand.GHZ_5 -> (ap.channelWidthMhz / 10).coerceAtLeast(2)
                    WifiBand.GHZ_6 -> (ap.channelWidthMhz / 10).coerceAtLeast(2)
                }
                if (dist <= overlapRange) {
                    if (dist == 0) count++
                    val linearPower = 10.0.pow((ap.rssiDbm + 100.0) / 10.0)
                    val weight = 1.0 - (dist.toDouble() / (overlapRange + 1.0))
                    interference += linearPower * weight
                }
            }
            val label = when {
                interference < 40 -> "Clear"
                interference < 250 -> "Good"
                interference < 1200 -> "Busy"
                else -> "Congested"
            }
            ChannelRecommendation(ch, interference, count, label)
        }.sortedBy { it.interferenceScore }
    }

    fun getTrafficBytes(): Pair<Long, Long> {
        val rx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
        val tx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
        return rx to tx
    }

    companion object {
        fun frequencyToBand(freqMhz: Int): WifiBand = when {
            freqMhz >= 5925 -> WifiBand.GHZ_6
            freqMhz >= 4900 -> WifiBand.GHZ_5
            else -> WifiBand.GHZ_2_4
        }

        fun frequencyToChannel(freqMhz: Int): Int = when {
            freqMhz == 2484 -> 14
            freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
            freqMhz in 5170..5895 -> (freqMhz - 5000) / 5
            freqMhz == 5935 -> 2
            freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
            else -> 0
        }

        private fun wifiStandardLabel(standard: Int): String = when (standard) {
            1 -> "Wi-Fi 4 (b/g/n)"
            4 -> "Wi-Fi 4 (n)"
            5 -> "Wi-Fi 5 (ac)"
            6 -> "Wi-Fi 6 (ax)"
            7 -> "Wi-Fi 6/7 (ad)"
            8 -> "Wi-Fi 7 (be)"
            else -> "Wi-Fi"
        }

        private fun parseSecurity(caps: String): String = when {
            caps.contains("SAE", ignoreCase = true) && caps.contains("PSK", ignoreCase = true) -> "WPA2/WPA3"
            caps.contains("SAE", ignoreCase = true) -> "WPA3"
            caps.contains("WPA2", ignoreCase = true) || caps.contains("RSN", ignoreCase = true) -> "WPA2"
            caps.contains("WPA", ignoreCase = true) -> "WPA"
            caps.contains("WEP", ignoreCase = true) -> "WEP"
            else -> "Open"
        }

        private fun intToIpv4LittleEndian(ip: Int): String {
            return "${ip and 0xFF}.${(ip shr 8) and 0xFF}.${(ip shr 16) and 0xFF}.${(ip shr 24) and 0xFF}"
        }
    }
}
