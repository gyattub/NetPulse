package com.netpulse.admin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netpulse.admin.model.PingSample
import com.netpulse.admin.model.PortScanResult
import com.netpulse.admin.model.TracerouteHop
import com.netpulse.admin.network.DiagnosticsEngine
import com.netpulse.admin.ui.components.NocCard
import com.netpulse.admin.ui.components.SectionHeader
import com.netpulse.admin.ui.components.SegmentedPillBar
import com.netpulse.admin.ui.components.SparklineChart
import com.netpulse.admin.ui.components.StatusPill
import com.netpulse.admin.ui.theme.LocalNocColors
import com.netpulse.admin.util.ShareUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    gatewayIp: String,
    presetHost: String?,
    presetTab: Int?,
    onPresetConsumed: () -> Unit
) {
    val c = LocalNocColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var subTab by remember { mutableStateOf(0) }
    var targetHost by remember { mutableStateOf(gatewayIp.takeIf { it != "—" } ?: "1.1.1.1") }

    val pingSamples = remember { mutableStateListOf<PingSample>() }
    var pingRunning by remember { mutableStateOf(false) }
    var pingJob by remember { mutableStateOf<Job?>(null) }

    val hops = remember { mutableStateListOf<TracerouteHop>() }
    var traceRunning by remember { mutableStateOf(false) }
    var traceJob by remember { mutableStateOf<Job?>(null) }

    val portResults = remember { mutableStateListOf<PortScanResult>() }
    var portRunning by remember { mutableStateOf(false) }
    var portJob by remember { mutableStateOf<Job?>(null) }
    var customPortMode by remember { mutableStateOf(false) }
    var portRangeInput by remember { mutableStateOf("1-1024") }
    var showClosedPorts by remember { mutableStateOf(false) }
    var portProgress by remember { mutableStateOf(0f) }

    LaunchedEffect(presetHost, presetTab) {
        if (presetHost != null) {
            targetHost = presetHost
            subTab = presetTab ?: 0
            onPresetConsumed()
        }
    }

    val pingStats = remember(pingSamples.size) { DiagnosticsEngine.computePingStats(pingSamples.toList()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SegmentedPillBar(
                options = listOf("Ping / MTR", "Traceroute", "Port Scan"),
                selectedIndex = subTab,
                onSelected = { subTab = it }
            )
        }

        item {
            NocCard {
                OutlinedTextField(
                    value = targetHost,
                    onValueChange = { targetHost = it },
                    label = { Text("Target Host / IPv4") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val gw = gatewayIp.takeIf { it != "—" }
                    listOfNotNull(gw, "1.1.1.1", "8.8.8.8").distinct().forEach { preset ->
                        FilterChip(
                            selected = targetHost == preset,
                            onClick = { targetHost = preset },
                            label = { Text(if (preset == gw) "GW ($preset)" else preset, fontSize = 11.sp) }
                        )
                    }
                }
            }
        }

        when (subTab) {
            0 -> {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (pingRunning) {
                                    pingJob?.cancel()
                                    pingRunning = false
                                } else {
                                    pingSamples.clear()
                                    pingRunning = true
                                    pingJob = scope.launch {
                                        try {
                                            var seq = 1
                                            while (isActive) {
                                                val sample = DiagnosticsEngine.pingOnce(targetHost, seq++)
                                                pingSamples.add(0, sample)
                                                if (pingSamples.size > 120) pingSamples.removeAt(pingSamples.lastIndex)
                                                delay(850)
                                            }
                                        } catch (_: CancellationException) {
                                        } finally {
                                            pingRunning = false
                                        }
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = if (pingRunning) c.fault else c.primary),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                if (pingRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = if (pingRunning) Color.White else Color(0xFF00141A)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (pingRunning) "Stop Ping" else "Start Ping",
                                color = if (pingRunning) Color.White else Color(0xFF00141A),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        IconButton(
                            onClick = {
                                val csv = buildString {
                                    append("Seq,Host,Success,RttMs,TTL,Message\n")
                                    pingSamples.reversed().forEach {
                                        append("${it.seq},$targetHost,${it.success},${it.rttMs ?: ""},${it.ttl ?: ""},${it.message}\n")
                                    }
                                }
                                ShareUtils.shareText(context, "Ping CSV ($targetHost)", csv, "text/csv")
                            },
                            enabled = pingSamples.isNotEmpty()
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Export CSV", tint = c.primary)
                        }
                    }
                }

                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NocCard(modifier = Modifier.weight(1f), elevated = true) {
                            Text("LOSS", color = c.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                String.format(Locale.US, "%.1f%%", pingStats.lossPercent),
                                color = if (pingStats.lossPercent > 0) c.fault else c.healthy,
                                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            )
                            Text("${pingStats.received}/${pingStats.sent}", color = c.textMuted, fontSize = 10.sp)
                        }
                        NocCard(modifier = Modifier.weight(1f), elevated = true) {
                            Text("AVG / JITTER", color = c.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                pingStats.avgMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "—",
                                color = c.primary,
                                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            )
                            Text(
                                pingStats.jitterMs?.let { String.format(Locale.US, "±%.1f ms", it) } ?: "—",
                                color = c.textMuted,
                                fontSize = 10.sp
                            )
                        }
                        NocCard(modifier = Modifier.weight(1f), elevated = true) {
                            Text("MIN / MAX", color = c.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                pingStats.minMs?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                                color = c.healthy,
                                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            )
                            Text(
                                pingStats.maxMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "—",
                                color = c.warning,
                                fontSize = 10.sp
                            )
                        }
                    }
                }

                if (pingSamples.size >= 2) {
                    item {
                        val series = pingSamples.reversed().map { it.rttMs?.toFloat() ?: 0f }
                        SparklineChart(values = series, lineColor = c.primary, height = 74.dp)
                    }
                }

                items(pingSamples, key = { it.seq }) { s ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.surface)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("#${s.seq}", color = c.textMuted, style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp))
                            Text(s.message, color = c.textPrimary, fontSize = 12.sp)
                        }
                        Text(
                            text = if (s.success && s.rttMs != null) {
                                "${String.format(Locale.US, "%.1f", s.rttMs)} ms · TTL ${s.ttl ?: "—"}"
                            } else {
                                "TIMEOUT"
                            },
                            color = if (s.success) c.healthy else c.fault,
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }

            1 -> {
                item {
                    Button(
                        onClick = {
                            if (traceRunning) {
                                traceJob?.cancel()
                                traceRunning = false
                            } else {
                                hops.clear()
                                traceRunning = true
                                traceJob = scope.launch {
                                    try {
                                        var consecutiveTimeouts = 0
                                        val seenIntermediateIps = mutableSetOf<String>()
                                        for (ttl in 1..24) {
                                            if (!isActive) break
                                            val hop = DiagnosticsEngine.tracerouteHop(
                                                rawHost = targetHost,
                                                ttl = ttl,
                                                knownIntermediateIps = seenIntermediateIps
                                            )
                                            hops.add(hop)
                                            if (hop.reachedDestination) break
                                            if (hop.timedOut) {
                                                consecutiveTimeouts++
                                                if (consecutiveTimeouts >= 4) break
                                            } else {
                                                consecutiveTimeouts = 0
                                                if (hop.ip.isNotBlank() && hop.ip != "*") {
                                                    seenIntermediateIps.add(hop.ip)
                                                }
                                            }
                                        }
                                    } catch (_: CancellationException) {
                                    } finally {
                                        traceRunning = false
                                    }
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = if (traceRunning) c.fault else c.primary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            if (traceRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = if (traceRunning) Color.White else Color(0xFF00141A)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (traceRunning) "Stop Traceroute" else "Run Traceroute (Max 24 Hops)",
                            color = if (traceRunning) Color.White else Color(0xFF00141A),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                val maxRtt = hops.mapNotNull { it.rttMs }.maxOrNull()?.coerceAtLeast(1.0) ?: 100.0
                items(hops, key = { it.ttl }) { hop ->
                    NocCard(elevated = hop.reachedDestination) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                StatusPill(
                                    "${hop.ttl}",
                                    if (hop.reachedDestination) c.healthy else if (hop.timedOut) c.warning else c.primary
                                )
                                Column {
                                    Text(
                                        text = if (hop.timedOut) "* * *" else hop.ip,
                                        color = if (hop.timedOut) c.textMuted else c.textPrimary,
                                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    )
                                    if (hop.hostname.isNotBlank()) {
                                        Text(hop.hostname, color = c.textMuted, fontSize = 11.sp, maxLines = 1)
                                    }
                                }
                            }
                            Text(
                                text = hop.rttMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "—",
                                color = if (hop.reachedDestination) c.healthy else c.primary,
                                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            )
                        }
                        if (hop.rttMs != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { (hop.rttMs / maxRtt).toFloat().coerceIn(0.05f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                                color = if (hop.reachedDestination) c.healthy else c.primary,
                                trackColor = c.surfaceElevated
                            )
                        }
                    }
                }
            }

            2 -> {
                item {
                    NocCard(elevated = true) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !customPortMode,
                                onClick = { customPortMode = false },
                                label = { Text("Common 25", fontSize = 11.sp) }
                            )
                            FilterChip(
                                selected = customPortMode,
                                onClick = { customPortMode = true },
                                label = { Text("Custom Range", fontSize = 11.sp) }
                            )
                            FilterChip(
                                selected = showClosedPorts,
                                onClick = { showClosedPorts = !showClosedPorts },
                                label = { Text("Show Closed", fontSize = 11.sp) }
                            )
                        }
                        if (customPortMode) {
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedTextField(
                                value = portRangeInput,
                                onValueChange = { portRangeInput = it },
                                label = { Text("Ports (e.g. 1-1024 or 22,80,443)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                if (portRunning) {
                                    portJob?.cancel()
                                    portRunning = false
                                } else {
                                    val ports = if (!customPortMode) {
                                        DiagnosticsEngine.COMMON_PORTS.map { it.first }
                                    } else {
                                        parsePortList(portRangeInput)
                                    }
                                    portResults.clear()
                                    portProgress = 0f
                                    portRunning = true
                                    portJob = scope.launch {
                                        try {
                                            var done = 0
                                            DiagnosticsEngine.scanPortsBatch(targetHost, ports) { res ->
                                                launch {
                                                    portResults.add(res)
                                                    done++
                                                    portProgress = done.toFloat() / ports.size.coerceAtLeast(1)
                                                }
                                            }
                                        } catch (_: CancellationException) {
                                        } finally {
                                            portRunning = false
                                        }
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = if (portRunning) c.fault else c.primary),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (portRunning) "Stop Port Scan" else "Start TCP Scan",
                                color = if (portRunning) Color.White else Color(0xFF00141A),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (portRunning || portProgress > 0f) {
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { portProgress },
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                                color = c.primary,
                                trackColor = c.surface
                            )
                        }
                    }
                }

                val filteredPorts = portResults
                    .filter { showClosedPorts || it.open }
                    .sortedWith(compareByDescending<PortScanResult> { it.open }.thenBy { it.port })

                item {
                    SectionHeader("Results (${portResults.count { it.open }} open / ${portResults.size} scanned)")
                }

                items(filteredPorts, key = { it.port }) { p ->
                    NocCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${p.port}/TCP",
                                    color = if (p.open) c.healthy else c.textMuted,
                                    style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                )
                                Text(p.service, color = c.textPrimary, fontSize = 12.sp)
                            }
                            StatusPill(if (p.open) "OPEN · ${p.latencyMs}ms" else "CLOSED", if (p.open) c.healthy else c.textMuted)
                        }
                        if (p.banner.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(c.surfaceElevated)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(p.banner, color = c.textMuted, style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

private fun parsePortList(raw: String): List<Int> {
    val result = linkedSetOf<Int>()
    raw.split(",").forEach { token ->
        val t = token.trim()
        if (t.contains("-")) {
            val parts = t.split("-")
            val s = parts.getOrNull(0)?.toIntOrNull()
            val e = parts.getOrNull(1)?.toIntOrNull()
            if (s != null && e != null) {
                val lo = minOf(s, e).coerceIn(1, 65535)
                val hi = maxOf(s, e).coerceIn(1, 65535)
                for (p in lo..minOf(hi, lo + 2048)) result.add(p)
            }
        } else {
            t.toIntOrNull()?.takeIf { it in 1..65535 }?.let { result.add(it) }
        }
    }
    return if (result.isEmpty()) DiagnosticsEngine.COMMON_PORTS.map { it.first } else result.toList()
}
