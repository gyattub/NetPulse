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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netpulse.admin.model.ActiveLinkInfo
import com.netpulse.admin.ui.components.CopyableTile
import com.netpulse.admin.ui.components.NocCard
import com.netpulse.admin.ui.components.SectionHeader
import com.netpulse.admin.ui.components.SparklineChart
import com.netpulse.admin.ui.components.StatusPill
import com.netpulse.admin.ui.components.rssiAccent
import com.netpulse.admin.ui.theme.LocalNocColors
import com.netpulse.admin.util.ShareUtils
import java.util.Locale

@Composable
fun HomeScreen(
    linkInfo: ActiveLinkInfo,
    rxHistoryBps: List<Float>,
    txHistoryBps: List<Float>,
    onRefresh: () -> Unit,
    onRequestPermissions: () -> Unit,
    onJumpPingGateway: (String) -> Unit,
    onJumpWifi: () -> Unit,
    onJumpSpeed: () -> Unit,
    onJumpLan: () -> Unit
) {
    val c = LocalNocColors.current
    val context = LocalContext.current
    val latestRx = rxHistoryBps.lastOrNull()?.toDouble() ?: 0.0
    val latestTx = txHistoryBps.lastOrNull()?.toDouble() ?: 0.0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (linkInfo.isWifi && !linkInfo.locationPermissionGranted) {
            item {
                NocCard(elevated = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = c.warning)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Location permission needed for Wi-Fi SSID & scans",
                                color = c.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Android requires Location / Nearby Wi-Fi Devices to read SSID, BSSID, and nearby APs.",
                                color = c.textMuted,
                                fontSize = 11.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onRequestPermissions,
                            colors = ButtonDefaults.buttonColors(containerColor = c.warning),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Grant", color = Color(0xFF1A1100), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Active link hero card
        item {
            val sigColor = if (linkInfo.isWifi) rssiAccent(linkInfo.rssiDbm, c.healthy, c.warning, c.fault) else c.primary
            NocCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(
                            text = if (linkInfo.connected) linkInfo.transportLabel else "Offline",
                            accent = if (linkInfo.connected) c.healthy else c.fault,
                            showDot = true
                        )
                        if (linkInfo.isVpn) StatusPill("VPN", c.secondary)
                        if (linkInfo.isMetered) StatusPill("Metered", c.warning)
                    }
                    IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh link", tint = c.textMuted)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (linkInfo.isWifi) linkInfo.ssid else linkInfo.interfaceName,
                    color = c.textPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (linkInfo.isWifi) {
                        "${linkInfo.wifiStandard} · ${linkInfo.band?.label ?: "—"} · Ch ${linkInfo.channel ?: "—"}"
                    } else {
                        "Interface ${linkInfo.interfaceName}"
                    },
                    color = c.textMuted,
                    fontSize = 12.sp
                )

                if (linkInfo.isWifi) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("SIGNAL", color = c.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = linkInfo.rssiDbm?.let { "$it dBm" } ?: "—",
                                color = sigColor,
                                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("LINK SPEED", color = c.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = linkInfo.linkSpeedMbps?.let { "$it Mbps" } ?: "—",
                                color = c.textPrimary,
                                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("FREQ", color = c.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = linkInfo.frequencyMhz?.let { "$it MHz" } ?: "—",
                                color = c.textPrimary,
                                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }

        // Quick actions
        item {
            SectionHeader("Quick Actions")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onJumpPingGateway(linkInfo.gateway.takeIf { it != "—" } ?: "1.1.1.1") },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)
                ) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Ping GW", fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onJumpWifi,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)
                ) {
                    Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Scan", fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onJumpSpeed,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)
                ) {
                    Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Speed", fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onJumpLan,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)
                ) {
                    Icon(Icons.Rounded.Lan, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("LAN", fontSize = 11.sp, maxLines = 1)
                }
            }
        }

        // Live throughput monitor
        item {
            NocCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("LIVE TRAFFIC (DEVICE)", color = c.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "↓ ${ShareUtils.formatRateBitsPerSec(latestRx)}",
                            color = c.primary,
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = "↑ ${ShareUtils.formatRateBitsPerSec(latestTx)}",
                            color = c.healthy,
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                SparklineChart(
                    values = rxHistoryBps,
                    lineColor = c.primary,
                    secondaryValues = txHistoryBps,
                    secondaryColor = c.healthy,
                    height = 82.dp
                )
            }
        }

        // Tap-to-copy IP/Link details grid
        item {
            SectionHeader("Addressing & Route (Tap to Copy)")
            val ipWithPrefix = if (linkInfo.prefixLength != null && linkInfo.localIpv4 != "—") {
                "${linkInfo.localIpv4}/${linkInfo.prefixLength}"
            } else {
                linkInfo.localIpv4
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CopyableTile(
                        label = "Local IPv4",
                        value = ipWithPrefix,
                        onCopy = { ShareUtils.copyToClipboard(context, "IPv4", linkInfo.localIpv4) },
                        modifier = Modifier.weight(1f),
                        valueColor = c.primary
                    )
                    CopyableTile(
                        label = "Default Gateway",
                        value = linkInfo.gateway,
                        onCopy = { ShareUtils.copyToClipboard(context, "Gateway", linkInfo.gateway) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val dnsJoined = if (linkInfo.dnsServers.isNotEmpty()) linkInfo.dnsServers.joinToString(", ") else "—"
                    CopyableTile(
                        label = "DNS Servers",
                        value = dnsJoined,
                        onCopy = { ShareUtils.copyToClipboard(context, "DNS", dnsJoined) },
                        modifier = Modifier.weight(1f)
                    )
                    CopyableTile(
                        label = "DHCP Server",
                        value = linkInfo.dhcpServer,
                        onCopy = { ShareUtils.copyToClipboard(context, "DHCP", linkInfo.dhcpServer) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CopyableTile(
                        label = "BSSID",
                        value = linkInfo.bssid,
                        onCopy = { ShareUtils.copyToClipboard(context, "BSSID", linkInfo.bssid) },
                        modifier = Modifier.weight(1f)
                    )
                    CopyableTile(
                        label = "Interface / MTU",
                        value = "${linkInfo.interfaceName} / ${linkInfo.mtu ?: "—"}",
                        onCopy = { ShareUtils.copyToClipboard(context, "Interface", linkInfo.interfaceName) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (linkInfo.localIpv6 != "—") {
                    CopyableTile(
                        label = "Global IPv6",
                        value = linkInfo.localIpv6,
                        onCopy = { ShareUtils.copyToClipboard(context, "IPv6", linkInfo.localIpv6) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}
