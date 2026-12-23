package com.netpulse.admin.network

import com.netpulse.admin.model.DnsRecord
import com.netpulse.admin.model.LanHost
import com.netpulse.admin.model.PingSample
import com.netpulse.admin.model.PingStats
import com.netpulse.admin.model.PortScanResult
import com.netpulse.admin.model.TracerouteHop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

object DiagnosticsEngine {

    private val HOST_REGEX = Regex("^[a-zA-Z0-9._:-]+$")
    private val TIME_REGEX = Regex("time=([\\d.]+)\\s*ms", RegexOption.IGNORE_CASE)
    private val TTL_REGEX = Regex("ttl=(\\d+)", RegexOption.IGNORE_CASE)
    private val FROM_REGEX = Regex("from\\s+([^\\s:]+)", RegexOption.IGNORE_CASE)
    private val PAREN_IP_REGEX = Regex("\\(([\\d.:a-fA-F]+)\\)")

    val COMMON_PORTS: List<Pair<Int, String>> = listOf(
        21 to "FTP",
        22 to "SSH",
        23 to "Telnet",
        25 to "SMTP",
        53 to "DNS",
        80 to "HTTP",
        110 to "POP3",
        123 to "NTP",
        139 to "NetBIOS",
        143 to "IMAP",
        161 to "SNMP",
        389 to "LDAP",
        443 to "HTTPS",
        445 to "SMB",
        554 to "RTSP",
        636 to "LDAPS",
        993 to "IMAPS",
        1433 to "MSSQL",
        1883 to "MQTT",
        3306 to "MySQL",
        3389 to "RDP",
        5432 to "Postgres",
        8080 to "HTTP-Alt",
        8443 to "HTTPS-Alt",
        9100 to "JetDirect"
    )

    private val SERVICE_MAP = COMMON_PORTS.toMap()

    fun sanitizeHost(raw: String): String? {
        val h = raw.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore("?")
            .trim()
        if (h.isEmpty() || h.length > 253) return null
        if (!HOST_REGEX.matches(h)) return null
        return h
    }

    suspend fun pingOnce(rawHost: String, seq: Int, timeoutSec: Int = 1): PingSample =
        withContext(Dispatchers.IO) {
            val host = sanitizeHost(rawHost)
                ?: return@withContext PingSample(seq, false, null, null, "Invalid hostname or IP")
            try {
                val proc = ProcessBuilder(
                    "/system/bin/ping",
                    "-c", "1",
                    "-W", timeoutSec.coerceIn(1, 5).toString(),
                    host
                ).redirectErrorStream(true).start()

                val output = proc.inputStream.bufferedReader().use(BufferedReader::readText)
                val exit = proc.waitFor()
                val timeMatch = TIME_REGEX.find(output)
                val ttlMatch = TTL_REGEX.find(output)
                val rtt = timeMatch?.groupValues?.get(1)?.toDoubleOrNull()
                val ttl = ttlMatch?.groupValues?.get(1)?.toIntOrNull()

                if (exit == 0 && rtt != null) {
                    val fromIp = FROM_REGEX.find(output)?.groupValues?.get(1) ?: host
                    PingSample(seq, true, rtt, ttl, "Reply from $fromIp")
                } else {
                    PingSample(seq, false, null, null, "Request timed out")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PingSample(seq, false, null, null, e.message ?: "Ping error")
            }
        }

    fun computePingStats(samples: List<PingSample>): PingStats {
        if (samples.isEmpty()) return PingStats()
        val sent = samples.size
        val rtts = samples.mapNotNull { it.rttMs }
        val recv = rtts.size
        val loss = ((sent - recv).toDouble() / sent.toDouble()) * 100.0
        if (rtts.isEmpty()) {
            return PingStats(sent = sent, received = 0, lossPercent = loss)
        }
        val min = rtts.minOrNull()
        val max = rtts.maxOrNull()
        val avg = rtts.average()
        val jitter = if (rtts.size >= 2) {
            rtts.zipWithNext { a, b -> abs(b - a) }.average()
        } else {
            0.0
        }
        return PingStats(sent, recv, loss, min, avg, max, jitter)
    }

    suspend fun tracerouteHop(
        rawHost: String,
        ttl: Int,
        timeoutSec: Int = 1,
        knownIntermediateIps: Set<String> = emptySet()
    ): TracerouteHop = withContext(Dispatchers.IO) {
        val host = sanitizeHost(rawHost)
            ?: return@withContext TracerouteHop(ttl, "*", "Invalid target", null, true, false)

        val resolvedTargetIp = try {
            InetAddress.getByName(host).hostAddress
        } catch (_: Exception) {
            null
        }

        try {
            val startNs = System.nanoTime()
            val proc = ProcessBuilder(
                "/system/bin/ping",
                "-c", "1",
                "-t", ttl.coerceIn(1, 30).toString(),
                "-W", timeoutSec.coerceIn(1, 3).toString(),
                host
            ).redirectErrorStream(true).start()

            val output = proc.inputStream.bufferedReader().use(BufferedReader::readText)
            val exit = proc.waitFor()
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

            val timeMatch = TIME_REGEX.find(output)
            val measuredRtt = timeMatch?.groupValues?.get(1)?.toDoubleOrNull()
            val parenIp = PAREN_IP_REGEX.find(output)?.groupValues?.get(1)
            val fromToken = FROM_REGEX.find(output)?.groupValues?.get(1)?.removeSuffix(":")
            val hopIp = (parenIp ?: fromToken).orEmpty().trim()

            val ttlExceeded = output.contains("Time to live exceeded", ignoreCase = true) ||
                output.contains("exceeded", ignoreCase = true)
            val echoReply = output.contains("bytes from", ignoreCase = true)

            if (hopIp.isBlank() || (!ttlExceeded && !echoReply)) {
                return@withContext TracerouteHop(ttl, "*", "", null, timedOut = true, reachedDestination = false)
            }

            val matchesTarget = resolvedTargetIp != null && hopIp == resolvedTargetIp
            val isDirectEchoWithoutPriorHops = exit == 0 &&
                echoReply &&
                !ttlExceeded &&
                matchesTarget &&
                ttl > 1 &&
                knownIntermediateIps.isEmpty()

            if (isDirectEchoWithoutPriorHops) {
                return@withContext TracerouteHop(
                    ttl = ttl,
                    ip = hopIp,
                    hostname = "ping -t ignored by Android (direct echo)",
                    rttMs = measuredRtt ?: elapsedMs,
                    timedOut = false,
                    reachedDestination = true
                )
            }

            val reached = exit == 0 && echoReply && !ttlExceeded && (resolvedTargetIp == null || matchesTarget)

            val revName = try {
                val addr = InetAddress.getByName(hopIp)
                val name = addr.canonicalHostName
                if (name == hopIp) "" else name
            } catch (_: Exception) {
                ""
            }

            TracerouteHop(
                ttl = ttl,
                ip = hopIp,
                hostname = revName,
                rttMs = measuredRtt ?: elapsedMs,
                timedOut = false,
                reachedDestination = reached
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            TracerouteHop(ttl, "*", "", null, timedOut = true, reachedDestination = false)
        }
    }

    suspend fun scanPort(rawHost: String, port: Int, timeoutMs: Int = 450): PortScanResult =
        withContext(Dispatchers.IO) {
            val host = sanitizeHost(rawHost) ?: rawHost
            val service = SERVICE_MAP[port] ?: "TCP/$port"
            val start = System.currentTimeMillis()
            var socket: Socket? = null
            try {
                socket = Socket()
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                val latency = System.currentTimeMillis() - start
                val banner = grabBannerSafely(socket, port, host)
                PortScanResult(port, service, true, latency, banner)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PortScanResult(port, service, false, System.currentTimeMillis() - start, "")
            } finally {
                try { socket?.close() } catch (_: Exception) {}
            }
        }

    private fun grabBannerSafely(socket: Socket, port: Int, host: String): String {
        return try {
            socket.soTimeout = 300
            if (port == 80 || port == 8080) {
                val req = "HEAD / HTTP/1.0\r\nHost: $host\r\n\r\n"
                socket.getOutputStream().write(req.toByteArray())
                socket.getOutputStream().flush()
            }
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val firstLine = reader.readLine().orEmpty().trim()
            firstLine.take(64)
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun scanPortsBatch(
        host: String,
        ports: List<Int>,
        concurrency: Int = 20,
        onResult: (PortScanResult) -> Unit
    ) = coroutineScope {
        val sem = Semaphore(concurrency)
        ports.map { port ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val res = scanPort(host, port)
                    onResult(res)
                }
            }
        }.awaitAll()
    }

    suspend fun sweepSubnet(
        subnetCidr: String,
        gatewayIp: String,
        selfIp: String,
        onProgress: (Int, Int) -> Unit,
        onHostFound: (LanHost) -> Unit
    ) = coroutineScope {
        val cidr = CidrCalculator.calculate(subnetCidr)
        if (!cidr.valid) return@coroutineScope
        val startLong = CidrCalculator.ipv4ToLong(cidr.firstUsable) ?: return@coroutineScope
        val endLong = CidrCalculator.ipv4ToLong(cidr.lastUsable) ?: return@coroutineScope
        val count = ((endLong - startLong) + 1L).coerceAtMost(254L).toInt()
        val ips = (0 until count).map { CidrCalculator.longToIpv4(startLong + it) }

        val sem = Semaphore(24)
        var done = 0
        val lock = Any()
        ips.map { ip ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val host = probeLanHost(ip, gatewayIp, selfIp)
                    if (host != null) {
                        onHostFound(host)
                    }
                    val currentDone = synchronized(lock) {
                        done += 1
                        done
                    }
                    onProgress(currentDone, count)
                }
            }
        }.awaitAll()
    }

    private fun probeLanHost(ip: String, gatewayIp: String, selfIp: String): LanHost? {
        val start = System.currentTimeMillis()
        var alive = if (ip == selfIp) {
            true
        } else {
            try {
                InetAddress.getByName(ip).isReachable(280)
            } catch (_: Exception) {
                false
            }
        }
        val probePorts = listOf(80, 443, 22, 445, 53)
        val openPorts = mutableListOf<Int>()
        for (p in probePorts) {
            try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(ip, p), 140)
                    openPorts.add(p)
                    alive = true
                }
            } catch (_: Exception) {
            }
        }
        if (!alive) return null
        val rtt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        val hostname = try {
            val resolved = InetAddress.getByName(ip).canonicalHostName
            if (resolved == ip) "" else resolved
        } catch (_: Exception) {
            ""
        }
        return LanHost(
            ip = ip,
            hostname = hostname,
            rttMs = rtt,
            openPorts = openPorts,
            isGateway = ip == gatewayIp,
            isSelf = ip == selfIp
        )
    }

    suspend fun lookupDns(rawDomain: String, recordType: String): Pair<List<DnsRecord>, String> =
        withContext(Dispatchers.IO) {
            val domain = sanitizeHost(rawDomain)
                ?: return@withContext emptyList<DnsRecord>() to "Invalid domain name"
            val encDomain = URLEncoder.encode(domain, "UTF-8")
            val encType = URLEncoder.encode(recordType.uppercase(), "UTF-8")
            val url = URL("https://cloudflare-dns.com/dns-query?name=$encDomain&type=$encType")

            try {
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 4000
                    setRequestProperty("Accept", "application/dns-json")
                }
                val code = conn.responseCode
                val body = conn.inputStream.bufferedReader().use(BufferedReader::readText)
                conn.disconnect()
                if (code == 200) {
                    val json = JSONObject(body)
                    val answer = json.optJSONArray("Answer")
                    val records = mutableListOf<DnsRecord>()
                    if (answer != null) {
                        for (i in 0 until answer.length()) {
                            val obj = answer.getJSONObject(i)
                            records.add(
                                DnsRecord(
                                    name = obj.optString("name", domain),
                                    type = dnsTypeCodeToName(obj.optInt("type", 0), recordType),
                                    ttl = obj.optInt("TTL", 0),
                                    data = obj.optString("data", ""),
                                    source = "DoH (Cloudflare)"
                                )
                            )
                        }
                    }
                    val note = if (records.isEmpty()) {
                        "No $recordType records returned (status ${json.optInt("Status")})"
                    } else {
                        ""
                    }
                    return@withContext records to note
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }

            if (recordType.uppercase() in listOf("A", "AAAA")) {
                return@withContext try {
                    val addrs = InetAddress.getAllByName(domain)
                    val recs = addrs.map {
                        val isV6 = it.address.size == 16
                        DnsRecord(
                            name = domain,
                            type = if (isV6) "AAAA" else "A",
                            ttl = 0,
                            data = it.hostAddress.orEmpty(),
                            source = "System DNS"
                        )
                    }
                    recs to "Used system resolver (DoH unavailable)"
                } catch (e: Exception) {
                    emptyList<DnsRecord>() to (e.message ?: "DNS lookup failed")
                }
            }

            emptyList<DnsRecord>() to "DoH unreachable (required for $recordType records)"
        }

    private fun dnsTypeCodeToName(code: Int, fallback: String): String = when (code) {
        1 -> "A"
        2 -> "NS"
        5 -> "CNAME"
        6 -> "SOA"
        12 -> "PTR"
        15 -> "MX"
        16 -> "TXT"
        28 -> "AAAA"
        else -> fallback
    }

    fun buildMagicPacket(macInput: String): Pair<ByteArray?, String> {
        val hex = macInput.replace(":", "").replace("-", "").replace(" ", "").uppercase()
        if (hex.length != 12 || !hex.all { it in '0'..'9' || it in 'A'..'F' }) {
            return null to "MAC must be 12 hex characters (e.g. AA:BB:CC:DD:EE:FF)"
        }
        val macBytes = ByteArray(6) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        val packet = ByteArray(102)
        for (i in 0 until 6) packet[i] = 0xFF.toByte()
        for (rep in 0 until 16) {
            System.arraycopy(macBytes, 0, packet, 6 + rep * 6, 6)
        }
        return packet to ""
    }

    fun formatMagicPacketHex(packet: ByteArray): String {
        val sb = StringBuilder()
        packet.forEachIndexed { idx, b ->
            if (idx > 0 && idx % 16 == 0) sb.append('\n')
            else if (idx > 0) sb.append(' ')
            sb.append(String.format("%02X", b))
        }
        return sb.toString()
    }

    suspend fun sendWakeOnLan(
        macInput: String,
        broadcastIp: String = "255.255.255.255",
        port: Int = 9
    ): Result<String> = withContext(Dispatchers.IO) {
        val (packet, err) = buildMagicPacket(macInput)
        if (packet == null) return@withContext Result.failure(IllegalArgumentException(err))
        try {
            val target = InetAddress.getByName(broadcastIp.trim().ifBlank { "255.255.255.255" })
            DatagramSocket().use { socket ->
                socket.broadcast = true
                val dgram = DatagramPacket(packet, packet.size, target, port.coerceIn(1, 65535))
                socket.send(dgram)
            }
            Result.success("Sent 102-byte Magic Packet to ${target.hostAddress}:$port")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
