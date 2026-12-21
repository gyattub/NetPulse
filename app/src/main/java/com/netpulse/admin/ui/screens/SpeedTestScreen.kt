package com.netpulse.admin.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netpulse.admin.model.SpeedTestPhase
import com.netpulse.admin.model.SpeedTestResult
import com.netpulse.admin.network.SpeedTestEngine
import com.netpulse.admin.ui.components.NocCard
import com.netpulse.admin.ui.components.SectionHeader
import com.netpulse.admin.ui.components.SparklineChart
import com.netpulse.admin.ui.components.SpeedArcGauge
import com.netpulse.admin.ui.components.StatusPill
import com.netpulse.admin.ui.theme.LocalNocColors
import com.netpulse.admin.util.ShareUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SpeedTestScreen(speedEngine: SpeedTestEngine) {
    val c = LocalNocColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var phase by remember { mutableStateOf(SpeedTestPhase.IDLE) }
    var liveMbps by remember { mutableStateOf(0.0) }
    var currentPing by remember { mutableStateOf<Double?>(null) }
    var currentJitter by remember { mutableStateOf<Double?>(null) }
    var currentResult by remember { mutableStateOf<SpeedTestResult?>(null) }
    var errorMsg by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(speedEngine.loadHistory()) }
    var useCustomServer by remember { mutableStateOf(false) }
    var customDownloadUrl by remember { mutableStateOf(SpeedTestEngine.DEFAULT_DOWNLOAD_URL) }
    var customUploadUrl by remember { mutableStateOf(SpeedTestEngine.DEFAULT_UPLOAD_URL) }
    val liveCurve = remember { mutableStateListOf<Float>() }
    var testJob by remember { mutableStateOf<Job?>(null) }

    val running = phase == SpeedTestPhase.LATENCY || phase == SpeedTestPhase.DOWNLOAD || phase == SpeedTestPhase.UPLOAD

    val startTest = {
        if (!running) {
            errorMsg = ""
            liveCurve.clear()
            currentResult = null
            currentPing = null
            currentJitter = null
            liveMbps = 0.0
            testJob = scope.launch {
                try {
                    val dlUrl = if (useCustomServer) customDownloadUrl.trim() else SpeedTestEngine.DEFAULT_DOWNLOAD_URL
                    val ulUrl = if (useCustomServer) customUploadUrl.trim() else SpeedTestEngine.DEFAULT_UPLOAD_URL
                    val label = if (useCustomServer) "Custom HTTP" else "Cloudflare Edge"
                    val res = speedEngine.runSpeedTest(
                        downloadUrl = dlUrl,
                        uploadUrl = ulUrl,
                        serverLabel = label,
                        onPhase = { p -> phase = p },
                        onLiveMbps = { mbps ->
                            liveMbps = mbps
                            liveCurve.add(mbps.toFloat())
                            if (liveCurve.size > 48) liveCurve.removeAt(0)
                        },
                        onLatencyReady = { p, j ->
                            currentPing = p
                            currentJitter = j
                        }
                    )
                    currentResult = res
                    history = speedEngine.saveResult(res)
                } catch (_: CancellationException) {
                    phase = SpeedTestPhase.IDLE
                } catch (e: Exception) {
                    errorMsg = e.message ?: "Speed test failed"
                    phase = SpeedTestPhase.ERROR
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !useCustomServer,
                    onClick = { useCustomServer = false },
                    label = { Text("Cloudflare Edge", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = useCustomServer,
                    onClick = { useCustomServer = true },
                    label = { Text("Custom HTTP Mirror", fontSize = 11.sp) }
                )
            }
        }

        if (useCustomServer) {
            item {
                NocCard(elevated = true) {
                    OutlinedTextField(
                        value = customDownloadUrl,
                        onValueChange = { customDownloadUrl = it },
                        label = { Text("Download URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = customUploadUrl,
                        onValueChange = { customUploadUrl = it },
                        label = { Text("Upload URL (POST)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item {
            NocCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val accent = when (phase) {
                        SpeedTestPhase.DOWNLOAD -> c.primary
                        SpeedTestPhase.UPLOAD -> c.healthy
                        SpeedTestPhase.ERROR -> c.fault
                        SpeedTestPhase.LATENCY -> c.warning
                        else -> c.primary
                    }
                    SpeedArcGauge(
                        mbps = liveMbps,
                        phaseLabel = phase.label,
                        accent = accent,
                        maxScaleMbps = maxOf(250.0, (liveMbps * 1.25))
                    )
                    if (errorMsg.isNotBlank()) {
                        Text(errorMsg, color = c.fault, fontSize = 12.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            if (running) {
                                testJob?.cancel()
                                phase = SpeedTestPhase.IDLE
                            } else {
                                startTest()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = if (running) c.fault else c.primary),
                        modifier = Modifier.fillMaxWidth(0.7f)
                    ) {
                        Icon(
                            if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = if (running) Color.White else Color(0xFF00141A)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (running) "STOP" else "RUN SPEED TEST",
                            color = if (running) Color.White else Color(0xFF00141A),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (liveCurve.size >= 2) {
                        Spacer(modifier = Modifier.height(12.dp))
                        SparklineChart(
                            values = liveCurve.toList(),
                            lineColor = if (phase == SpeedTestPhase.UPLOAD) c.healthy else c.primary,
                            height = 60.dp
                        )
                    }
                }
            }
        }

        // KPI summary strip
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val pingVal = currentResult?.pingMs ?: currentPing
                val jitterVal = currentResult?.jitterMs ?: currentJitter
                val bloat = currentResult?.bufferbloatGrade ?: "—"
                val bloatColor = when (bloat) {
                    "A+", "A" -> c.healthy
                    "B", "C" -> c.warning
                    "D", "F" -> c.fault
                    else -> c.textMuted
                }
                NocCard(modifier = Modifier.weight(1f), elevated = true) {
                    Text("PING", color = c.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(
                        pingVal?.let { String.format(Locale.US, "%.1f ms", it) } ?: "—",
                        color = c.textPrimary,
                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    )
                }
                NocCard(modifier = Modifier.weight(1f), elevated = true) {
                    Text("JITTER", color = c.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(
                        jitterVal?.let { String.format(Locale.US, "%.1f ms", it) } ?: "—",
                        color = c.textPrimary,
                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    )
                }
                NocCard(modifier = Modifier.weight(1f), elevated = true) {
                    Text("BLOAT", color = c.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(
                        bloat,
                        color = bloatColor,
                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    )
                }
            }
        }

        if (currentResult != null) {
            val r = currentResult!!
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NocCard(modifier = Modifier.weight(1f)) {
                        Text("DOWNLOAD", color = c.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            String.format(Locale.US, "%.2f Mbps", r.downloadMbps),
                            color = c.textPrimary,
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        )
                        Text("Loaded RTT: ${String.format(Locale.US, "%.1f ms", r.loadedPingMs)}", color = c.textMuted, fontSize = 10.sp)
                    }
                    NocCard(modifier = Modifier.weight(1f)) {
                        Text("UPLOAD", color = c.healthy, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            String.format(Locale.US, "%.2f Mbps", r.uploadMbps),
                            color = c.textPrimary,
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        )
                        Text(r.serverLabel, color = c.textMuted, fontSize = 10.sp)
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "Test History (${history.size})",
                trailing = {
                    if (history.isNotEmpty()) {
                        Row {
                            IconButton(
                                onClick = {
                                    val csv = buildString {
                                        append("Timestamp,Server,PingMs,JitterMs,LoadedPingMs,Bufferbloat,DownloadMbps,UploadMbps\n")
                                        history.forEach {
                                            append("${it.timestampLabel},${it.serverLabel},${String.format(Locale.US, "%.2f", it.pingMs)},${String.format(Locale.US, "%.2f", it.jitterMs)},${String.format(Locale.US, "%.2f", it.loadedPingMs)},${it.bufferbloatGrade},${String.format(Locale.US, "%.2f", it.downloadMbps)},${String.format(Locale.US, "%.2f", it.uploadMbps)}\n")
                                        }
                                    }
                                    ShareUtils.shareText(context, "NetPulse Speed History", csv, "text/csv")
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Export CSV", tint = c.primary, modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = {
                                    speedEngine.clearHistory()
                                    history = emptyList()
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Clear history", tint = c.textMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            )
        }

        items(history, key = { it.id }) { item ->
            NocCard(elevated = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(item.timestampLabel, color = c.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("${item.serverLabel} · ${String.format(Locale.US, "%.1f ms", item.pingMs)} ping", color = c.textMuted, fontSize = 10.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text("↓ ${String.format(Locale.US, "%.1f", item.downloadMbps)}", color = c.primary, style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                            Text("↑ ${String.format(Locale.US, "%.1f", item.uploadMbps)}", color = c.healthy, style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                        }
                        StatusPill(item.bufferbloatGrade, if (item.bufferbloatGrade in listOf("A+", "A")) c.healthy else c.warning)
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}
