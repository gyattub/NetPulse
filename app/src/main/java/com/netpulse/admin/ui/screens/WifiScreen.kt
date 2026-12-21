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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.netpulse.admin.model.WifiApInfo
import com.netpulse.admin.model.WifiBand
import com.netpulse.admin.network.NetworkInfoProvider
import com.netpulse.admin.ui.components.CopyableTile
import com.netpulse.admin.ui.components.NocCard
import com.netpulse.admin.ui.components.SectionHeader
import com.netpulse.admin.ui.components.SegmentedPillBar
import com.netpulse.admin.ui.components.SparklineChart
import com.netpulse.admin.ui.components.StatusPill
import com.netpulse.admin.ui.components.WifiSpectrumChart
import com.netpulse.admin.ui.components.rssiAccent
import com.netpulse.admin.ui.theme.LocalNocColors
import com.netpulse.admin.util.ShareUtils
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiScreen(
    provider: NetworkInfoProvider,
    locationGranted: Boolean,
    onRequestPermissions: () -> Unit
) {
    val c = LocalNocColors.current
    val context = LocalContext.current

    var selectedBandIndex by remember { mutableStateOf(0) }
    val selectedBand = WifiBand.entries[selectedBandIndex]
    var sortMode by remember { mutableStateOf("Signal") }
    var aps by remember { mutableStateOf(provider.getWifiScanResults()) }
    var scanStatus by remember { mutableStateOf("Showing cached Android Wi-Fi scan results.") }
    var walkingAp by remember { mutableStateOf<WifiApInfo?>(null) }

    val refreshResults: () -> Unit = {
        val accepted = provider.triggerWifiScan()
        aps = provider.getWifiScanResults()
        scanStatus = when {
            !locationGranted -> "Grant Location permission to populate SSID/BSSID & fresh scans."
            accepted -> "Scan requested (${aps.size} APs loaded). OS throttles to 4 scans/2 min."
            else -> "Scan throttled by Android OS; showing latest cached APs (${aps.size})."
        }
    }

    LaunchedEffect(locationGranted) {
        if (locationGranted) {
            aps = provider.getWifiScanResults()
        }
    }

    val bandAps = remember(aps, selectedBand, sortMode) {
        val filtered = aps.filter { it.band == selectedBand }
        when (sortMode) {
            "Channel" -> filtered.sortedBy { it.channel }
            "SSID" -> filtered.sortedBy { it.ssid.lowercase() }
            else -> filtered.sortedByDescending { it.rssiDbm }
        }
    }

    val recommendations = remember(aps, selectedBand) {
        provider.recommendBestChannels(aps, selectedBand).take(4)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Wi-Fi Analyzer", color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(scanStatus, color = c.textMuted, fontSize = 11.sp)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { if (!locationGranted) onRequestPermissions() else refreshResults() },
                    colors = ButtonDefaults.buttonColors(containerColor = c.primary),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color(0xFF00141A), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Scan", color = Color(0xFF00141A), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        item {
            SegmentedPillBar(
                options = WifiBand.entries.map { it.label },
                selectedIndex = selectedBandIndex,
                onSelected = { selectedBandIndex = it }
            )
        }

        item {
            NocCard {
                SectionHeader(
                    title = "Channel Spectrum (${selectedBand.label})",
                    trailing = { Text("${bandAps.size} APs", color = c.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                )
                Spacer(modifier = Modifier.height(6.dp))
                WifiSpectrumChart(aps = aps, band = selectedBand)
            }
        }

        item {
            SectionHeader("Recommended Channels")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                recommendations.forEach { rec ->
                    val recColor = when (rec.qualityLabel) {
                        "Clear", "Good" -> c.healthy
                        "Busy" -> c.warning
                        else -> c.fault
                    }
                    NocCard(modifier = Modifier.weight(1f), elevated = true) {
                        Text(
                            "CH ${rec.channel}",
                            color = c.textPrimary,
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(rec.qualityLabel, color = recColor, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        Text("${rec.apCount} AP", color = c.textMuted, fontSize = 10.sp)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader("Access Points (Tap for Walking Meter)")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Signal", "Channel", "SSID").forEach { mode ->
                    FilterChip(
                        selected = sortMode == mode,
                        onClick = { sortMode = mode },
                        label = { Text(mode, fontSize = 11.sp) }
                    )
                }
            }
        }

        if (bandAps.isEmpty()) {
            item {
                NocCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.Wifi, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(32.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (!locationGranted) {
                                "Location permission is required to view nearby Wi-Fi networks."
                            } else {
                                "No access points detected on ${selectedBand.label}. Tap Scan or switch bands."
                            },
                            color = c.textMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else {
            items(bandAps, key = { "${it.bssid}-${it.frequencyMhz}" }) { ap ->
                val accent = rssiAccent(ap.rssiDbm, c.healthy, c.warning, c.fault)
                val barFrac = ((ap.rssiDbm + 100f) / 65f).coerceIn(0.05f, 1f)
                NocCard(onClick = { walkingAp = ap }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ap.ssid,
                                color = c.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = ap.bssid,
                                color = c.textMuted,
                                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            )
                        }
                        Text(
                            text = "${ap.rssiDbm} dBm",
                            color = accent,
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { barFrac },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = accent,
                        trackColor = c.surfaceElevated
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill("CH ${ap.channel} · ${ap.channelWidthMhz}MHz", c.primary)
                        StatusPill(ap.security, c.secondary)
                        StatusPill(ap.standardLabel, c.textMuted)
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    val targetAp = walkingAp
    if (targetAp != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val samples = remember(targetAp.bssid) { mutableStateListOf((targetAp.rssiDbm + 100).toFloat()) }
        var liveRssi by remember(targetAp.bssid) { mutableStateOf(targetAp.rssiDbm) }

        LaunchedEffect(targetAp.bssid) {
            while (true) {
                delay(1200)
                val latest = provider.getWifiScanResults().firstOrNull { it.bssid == targetAp.bssid }
                val active = provider.getActiveLinkInfo()
                val updated = latest?.rssiDbm ?: if (active.bssid.equals(targetAp.bssid, ignoreCase = true)) active.rssiDbm else null
                if (updated != null) {
                    liveRssi = updated
                    samples.add((updated + 100).toFloat().coerceAtLeast(1f))
                    if (samples.size > 30) samples.removeAt(0)
                }
            }
        }

        val liveAccent = rssiAccent(liveRssi, c.healthy, c.warning, c.fault)
        ModalBottomSheet(
            onDismissRequest = { walkingAp = null },
            sheetState = sheetState,
            containerColor = c.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Signal Walking Meter", color = c.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(targetAp.ssid, color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(liveAccent.copy(alpha = 0.12f))
                        .padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$liveRssi dBm",
                            color = liveAccent,
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = when {
                                liveRssi >= -55 -> "Excellent — Right by AP"
                                liveRssi >= -67 -> "Strong — VoIP & Streaming OK"
                                liveRssi >= -77 -> "Fair — Usable"
                                else -> "Weak — Dead-zone risk"
                            },
                            color = c.textPrimary,
                            fontSize = 12.sp
                        )
                    }
                }
                SparklineChart(values = samples.toList(), lineColor = liveAccent, height = 80.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CopyableTile(
                        label = "BSSID",
                        value = targetAp.bssid,
                        onCopy = { ShareUtils.copyToClipboard(context, "BSSID", targetAp.bssid) },
                        modifier = Modifier.weight(1f)
                    )
                    CopyableTile(
                        label = "Channel",
                        value = "${targetAp.channel} (${targetAp.frequencyMhz} MHz)",
                        onCopy = { ShareUtils.copyToClipboard(context, "Channel", targetAp.channel.toString()) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = "Capabilities: ${targetAp.capabilities}",
                    color = c.textMuted,
                    style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
