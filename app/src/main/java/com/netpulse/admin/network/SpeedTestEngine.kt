package com.netpulse.admin.network

import android.content.Context
import com.netpulse.admin.model.SpeedTestPhase
import com.netpulse.admin.model.SpeedTestResult
import com.netpulse.admin.util.ShareUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs
import kotlin.random.Random

class SpeedTestEngine(context: Context) {

    private val prefs = context.getSharedPreferences("netpulse_speed_prefs", Context.MODE_PRIVATE)

    companion object {
        const val DEFAULT_DOWNLOAD_URL = "https://speed.cloudflare.com/__down?bytes=25000000"
        const val DEFAULT_UPLOAD_URL = "https://speed.cloudflare.com/__up"
        const val DEFAULT_LATENCY_URL = "https://speed.cloudflare.com/__down?bytes=0"
    }

    fun loadHistory(): List<SpeedTestResult> {
        val raw = prefs.getString("history_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SpeedTestResult(
                    id = o.optLong("id", i.toLong()),
                    timestampLabel = o.optString("timestamp", ""),
                    serverLabel = o.optString("server", "Cloudflare Edge"),
                    pingMs = o.optDouble("pingMs", 0.0),
                    jitterMs = o.optDouble("jitterMs", 0.0),
                    loadedPingMs = o.optDouble("loadedPingMs", 0.0),
                    bufferbloatGrade = o.optString("bufferbloatGrade", "—"),
                    downloadMbps = o.optDouble("downloadMbps", 0.0),
                    uploadMbps = o.optDouble("uploadMbps", 0.0)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveResult(result: SpeedTestResult): List<SpeedTestResult> {
        val updated = (listOf(result) + loadHistory()).take(25)
        val arr = JSONArray()
        updated.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("timestamp", r.timestampLabel)
                put("server", r.serverLabel)
                put("pingMs", r.pingMs)
                put("jitterMs", r.jitterMs)
                put("loadedPingMs", r.loadedPingMs)
                put("bufferbloatGrade", r.bufferbloatGrade)
                put("downloadMbps", r.downloadMbps)
                put("uploadMbps", r.uploadMbps)
            })
        }
        prefs.edit().putString("history_json", arr.toString()).apply()
        return updated
    }

    fun clearHistory() {
        prefs.edit().remove("history_json").apply()
    }

    suspend fun runSpeedTest(
        downloadUrl: String = DEFAULT_DOWNLOAD_URL,
        uploadUrl: String = DEFAULT_UPLOAD_URL,
        serverLabel: String = "Cloudflare Edge",
        onPhase: (SpeedTestPhase) -> Unit,
        onLiveMbps: (Double) -> Unit,
        onLatencyReady: (pingMs: Double, jitterMs: Double) -> Unit
    ): SpeedTestResult = withContext(Dispatchers.IO) {
        // Stage 1: Unloaded Latency
        onPhase(SpeedTestPhase.LATENCY)
        val latencyProbeTarget = if (downloadUrl.contains("cloudflare.com")) {
            DEFAULT_LATENCY_URL
        } else {
            downloadUrl
        }
        val baseRtts = measureHttpRtts(latencyProbeTarget, samples = 6)
        val avgPing = if (baseRtts.isNotEmpty()) baseRtts.average() else 0.0
        val jitter = if (baseRtts.size >= 2) baseRtts.zipWithNext { a, b -> abs(b - a) }.average() else 0.0
        onLatencyReady(avgPing, jitter)

        // Stage 2: Download + concurrent loaded latency probe
        onPhase(SpeedTestPhase.DOWNLOAD)
        var loadedPing = avgPing
        val dlMbps = coroutineScope {
            val probeJob = async(Dispatchers.IO) {
                measureHttpRtts(latencyProbeTarget, samples = 4)
            }
            val mbps = measureDownloadStream(downloadUrl, durationMs = 5500L, onProgress = onLiveMbps)
            val loadedRtts = probeJob.await()
            if (loadedRtts.isNotEmpty()) {
                loadedPing = loadedRtts.average()
            }
            mbps
        }

        // Stage 3: Upload
        onPhase(SpeedTestPhase.UPLOAD)
        onLiveMbps(0.0)
        val ulMbps = measureUploadStream(uploadUrl, durationMs = 5000L, onProgress = onLiveMbps)

        val grade = computeBufferbloatGrade(loadedPing - avgPing)
        onPhase(SpeedTestPhase.COMPLETE)

        SpeedTestResult(
            timestampLabel = ShareUtils.nowTimestamp(),
            serverLabel = serverLabel,
            pingMs = avgPing,
            jitterMs = jitter,
            loadedPingMs = loadedPing,
            bufferbloatGrade = grade,
            downloadMbps = dlMbps,
            uploadMbps = ulMbps
        )
    }

    private fun measureHttpRtts(urlStr: String, samples: Int): List<Double> {
        val rtts = mutableListOf<Double>()
        repeat(samples) {
            try {
                val startNs = System.nanoTime()
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    useCaches = false
                    connectTimeout = 4000
                    readTimeout = 4000
                }
                conn.inputStream.use { it.read() }
                val rttMs = (System.nanoTime() - startNs) / 1_000_000.0
                conn.disconnect()
                // Skip very first cold TLS handshake sample if we have enough tries
                if (it > 0 || samples == 1) rtts.add(rttMs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        return rtts
    }

    private fun measureDownloadStream(
        urlStr: String,
        durationMs: Long,
        onProgress: (Double) -> Unit
    ): Double {
        val startMs = System.currentTimeMillis()
        val warmupMs = 250L
        var measuredBytes = 0L
        var measureStartMs = 0L
        val buffer = ByteArray(32 * 1024)

        while (System.currentTimeMillis() - startMs < durationMs) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    useCaches = false
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                val stream: InputStream = conn.inputStream
                while (System.currentTimeMillis() - startMs < durationMs) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    val now = System.currentTimeMillis()
                    if (now - startMs >= warmupMs) {
                        if (measureStartMs == 0L) measureStartMs = now
                        measuredBytes += read.toLong()
                        val elapsedSec = ((now - measureStartMs).coerceAtLeast(1L)) / 1000.0
                        val mbps = (measuredBytes * 8.0) / (elapsedSec * 1_000_000.0)
                        onProgress(mbps)
                    }
                }
                stream.close()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                break
            } finally {
                conn?.disconnect()
            }
        }

        if (measureStartMs == 0L || measuredBytes == 0L) return 0.0
        val totalSec = ((System.currentTimeMillis() - measureStartMs).coerceAtLeast(1L)) / 1000.0
        return (measuredBytes * 8.0) / (totalSec * 1_000_000.0)
    }

    private fun measureUploadStream(
        urlStr: String,
        durationMs: Long,
        onProgress: (Double) -> Unit
    ): Double {
        val startMs = System.currentTimeMillis()
        val payload = ByteArray(512 * 1024).also { Random.nextBytes(it) }
        var totalBytesSent = 0L
        val measureStart = System.currentTimeMillis()

        while (System.currentTimeMillis() - startMs < durationMs) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    useCaches = false
                    connectTimeout = 5000
                    readTimeout = 5000
                    setFixedLengthStreamingMode(payload.size)
                    setRequestProperty("Content-Type", "application/octet-stream")
                }
                conn.outputStream.use { out ->
                    var offset = 0
                    val chunk = 64 * 1024
                    while (offset < payload.size && System.currentTimeMillis() - startMs < durationMs) {
                        val len = minOf(chunk, payload.size - offset)
                        out.write(payload, offset, len)
                        offset += len
                        totalBytesSent += len.toLong()
                        val elapsedSec = ((System.currentTimeMillis() - measureStart).coerceAtLeast(1L)) / 1000.0
                        val mbps = (totalBytesSent * 8.0) / (elapsedSec * 1_000_000.0)
                        onProgress(mbps)
                    }
                    out.flush()
                }
                // Consume response code to complete request cleanly
                conn.responseCode
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                break
            } finally {
                conn?.disconnect()
            }
        }
        if (totalBytesSent == 0L) return 0.0
        val totalSec = ((System.currentTimeMillis() - measureStart).coerceAtLeast(1L)) / 1000.0
        return (totalBytesSent * 8.0) / (totalSec * 1_000_000.0)
    }

    private fun computeBufferbloatGrade(deltaMs: Double): String {
        val d = deltaMs.coerceAtLeast(0.0)
        return when {
            d < 5.0 -> "A+"
            d < 15.0 -> "A"
            d < 30.0 -> "B"
            d < 60.0 -> "C"
            d < 120.0 -> "D"
            else -> "F"
        }
    }
}
