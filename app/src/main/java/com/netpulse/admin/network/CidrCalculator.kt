package com.netpulse.admin.network

import com.netpulse.admin.model.CidrResult
import com.netpulse.admin.model.SubnetSplit
import com.netpulse.admin.model.TransferEstimate
import com.netpulse.admin.util.ShareUtils

object CidrCalculator {
    private const val FULL_MASK = 0xFFFFFFFFL

    fun calculate(rawInput: String): CidrResult {
        val trimmed = rawInput.trim()
        val parts = trimmed.split("/")
        if (parts.size != 2) {
            return CidrResult(valid = false, input = rawInput, error = "Use IPv4/prefix format, e.g. 192.168.10.0/24")
        }
        val ipLong = ipv4ToLong(parts[0])
            ?: return CidrResult(valid = false, input = rawInput, error = "Invalid IPv4 address")
        val prefix = parts[1].toIntOrNull()
        if (prefix == null || prefix !in 0..32) {
            return CidrResult(valid = false, input = rawInput, error = "Prefix length must be 0..32")
        }

        val mask = if (prefix == 0) 0L else (FULL_MASK shl (32 - prefix)) and FULL_MASK
        val wildcard = mask.inv() and FULL_MASK
        val network = ipLong and mask
        val broadcast = network or wildcard
        val total = if (prefix == 0) 4294967296L else 1L shl (32 - prefix)
        val usable = when (prefix) {
            32 -> 1L
            31 -> 2L
            else -> (total - 2L).coerceAtLeast(0L)
        }
        val firstUsable = if (prefix >= 31) network else network + 1L
        val lastUsable = if (prefix >= 31) broadcast else broadcast - 1L

        val firstOctet = ((network shr 24) and 0xFFL).toInt()
        val ipClass = when (firstOctet) {
            in 1..126 -> "Class A"
            127 -> "Loopback"
            in 128..191 -> "Class B"
            in 192..223 -> "Class C"
            in 224..239 -> "Class D (Multicast)"
            else -> "Class E / Reserved"
        }

        val addressType = when {
            isPrivateRfc1918(network) -> "Private (RFC 1918)"
            firstOctet == 100 && (((network shr 16) and 0xFFL) in 64..127) -> "CGNAT (RFC 6598)"
            firstOctet == 169 && (((network shr 16) and 0xFFL) == 254L) -> "Link-Local (APIPA)"
            firstOctet == 127 -> "Loopback"
            firstOctet in 224..239 -> "Multicast"
            else -> "Public / Routable"
        }

        val splits = if (prefix <= 30) {
            val childPrefix = prefix + 2
            val childSize = 1L shl (32 - childPrefix)
            (0 until 4).map { idx ->
                val subNet = network + (idx * childSize)
                val subBcast = subNet + childSize - 1L
                val subFirst = if (childPrefix >= 31) subNet else subNet + 1L
                val subLast = if (childPrefix >= 31) subBcast else subBcast - 1L
                val subUsable = when (childPrefix) {
                    32 -> 1L
                    31 -> 2L
                    else -> childSize - 2L
                }
                SubnetSplit(
                    cidr = "${longToIpv4(subNet)}/$childPrefix",
                    network = longToIpv4(subNet),
                    broadcast = longToIpv4(subBcast),
                    firstUsable = longToIpv4(subFirst),
                    lastUsable = longToIpv4(subLast),
                    usableHosts = subUsable
                )
            }
        } else {
            emptyList()
        }

        return CidrResult(
            valid = true,
            input = rawInput,
            normalizedCidr = "${longToIpv4(network)}/$prefix",
            networkAddress = longToIpv4(network),
            broadcastAddress = longToIpv4(broadcast),
            subnetMask = longToIpv4(mask),
            wildcardMask = longToIpv4(wildcard),
            binaryMask = toBinaryDotted(mask),
            firstUsable = longToIpv4(firstUsable),
            lastUsable = longToIpv4(lastUsable),
            totalAddresses = total,
            usableHosts = usable,
            ipClass = ipClass,
            addressType = addressType,
            splits = splits
        )
    }

    fun calculateTransferTime(sizeValue: Double, sizeUnitMultiplierBytes: Double, linkMbps: Double, overheadPct: Double): TransferEstimate {
        if (sizeValue <= 0 || linkMbps <= 0) {
            return TransferEstimate(0.0, 0.0, "—")
        }
        val overheadFactor = (1.0 - (overheadPct.coerceIn(0.0, 80.0) / 100.0))
        val effectiveMbps = linkMbps * overheadFactor
        val totalBits = sizeValue * sizeUnitMultiplierBytes * 8.0
        val seconds = totalBits / (effectiveMbps * 1_000_000.0)
        return TransferEstimate(
            effectiveMbps = effectiveMbps,
            durationSeconds = seconds,
            formattedDuration = ShareUtils.formatDuration(seconds)
        )
    }

    fun ipv4ToLong(ip: String): Long? {
        val octets = ip.trim().split(".")
        if (octets.size != 4) return null
        var result = 0L
        for (o in octets) {
            val v = o.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            result = (result shl 8) or v.toLong()
        }
        return result and FULL_MASK
    }

    fun longToIpv4(value: Long): String {
        val a = (value shr 24) and 0xFFL
        val b = (value shr 16) and 0xFFL
        val c = (value shr 8) and 0xFFL
        val d = value and 0xFFL
        return "$a.$b.$c.$d"
    }

    private fun toBinaryDotted(mask: Long): String {
        return listOf(24, 16, 8, 0).joinToString(".") { shift ->
            val oct = ((mask shr shift) and 0xFFL).toInt()
            oct.toString(2).padStart(8, '0')
        }
    }

    private fun isPrivateRfc1918(ip: Long): Boolean {
        val first = (ip shr 24) and 0xFFL
        val second = (ip shr 16) and 0xFFL
        return first == 10L ||
            (first == 172L && second in 16..31) ||
            (first == 192L && second == 168L)
    }
}
