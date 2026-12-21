package com.netpulse.admin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netpulse.admin.model.ActiveLinkInfo
import com.netpulse.admin.model.DnsRecord
import com.netpulse.admin.model.LanHost
import com.netpulse.admin.network.CidrCalculator
import com.netpulse.admin.network.DiagnosticsEngine
import com.netpulse.admin.ui.components.CopyableTile
import com.netpulse.admin.ui.components.NocCard
import com.netpulse.admin.ui.components.SectionHeader
import com.netpulse.admin.ui.components.SegmentedPillBar
import com.netpulse.admin.ui.components.StatusPill
import com.netpulse.admin.ui.theme.LocalNocColors
import com.netpulse.admin.util.ShareUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

@Composable
fun ToolsScreen(
    linkInfo: ActiveLinkInfo,
    initialSubTab: Int = 0,
    onJumpDiag: (host: String, diagTab: Int) -> Unit
) {
    val c = LocalNocColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var subTab by remember(initialSubTab) { mutableStateOf(initialSubTab) } // 0=LAN,1=CIDR,2=DNS,3=WoL,4=Calc

    // LAN sweep state
    var subnetInput by remember(linkInfo.subnetCidr) { mutableStateOf(linkInfo.subnetCidr) }
    val lanHosts = remember { mutableStateListOf<LanHost>() }
    var lanRunning by remember { mutableStateOf(false) }
    var lanProgress by remember { mutableStateOf(0f) }
    var lanJob by remember { mutableStateOf<Job?>(null) }

    // CIDR state
    var cidrInput by remember(linkInfo.subnetCidr) { mutableStateOf(linkInfo.subnetCidr) }
    val cidrResult = remember(cidrInput) { CidrCalculator.calculate(cidrInput) }
    var showSplits by remember { mutableStateOf(false) }

    // DNS state
    var dnsDomain by remember { mutableStateOf("cloudflare.com") }
    var dnsType by remember { mutableStateOf("A") }
    var dnsLoading by remember { mutableStateOf(false) }
    var dnsNote by remember { mutableStateOf("") }
    var dnsRecords by remember { mutableStateOf<List<DnsRecord>>(emptyList()) }

    // WoL state
    var wolMac by remember { mutableStateOf("AA:BB:CC:DD:EE:FF") }
    var wolBroadcast by remember { mutableStateOf("255.255.255.255") }
    var wolPort by remember { mutableStateOf("9") }
    var wolStatus by remember { mutableStateOf("") }
    val magicPacketPair = remember(wolMac) { DiagnosticsEngine.buildMagicPacket(wolMac) }

    // Transfer calc state
    var fileSizeInput by remember { mutableStateOf("50") }
    var unitIdx by remember { mutableStateOf(2) } // 0=MB, 1=MB(MiB), 2=GB, 3=TB
    var linkSpeedInput by remember { mutableStateOf("1000") }
    var overheadInput by remember { mutableStateOf("6") }

    val unitLabels = listOf("MB", "MiB", "GB", "TB")
    val unitBytes = listOf(1_000_000.0, 1_048_576.0, 1_000_000_000.0, 1_000_000_000_000.0)
    val transferEst = CidrCalculator.calculateTransferTime(
        sizeValue = fileSizeInput.toDoubleOrNull() ?: 0.0,
        sizeUnitMultiplierBytes = unitBytes[unitIdx],
        linkMbps = linkSpeedInput.toDoubleOrNull() ?: 0.0,
        overheadPct = overheadInput.toDoubleOrNull() ?: 6.0
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SegmentedPillBar(
                options = listOf("LAN", "CIDR", "DNS", "WoL", "Calc"),
                selectedIndex = subTab,
                onSelected = { subTab = it }
            )
        }

        when (subTab) {
            0 -> {
                item {
                    NocCard {
                        OutlinedTextField(
                            value = subnetInput,
                            onValueChange = { subnetInput = it },
                            label = { Text("Subnet to Sweep (/24 recommended)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Uses ICMP reachability + TCP probe (ports 80/443/22/445/53). Android 10+ restricts reading /proc/net/arp MAC tables for non-system apps.",
                            color = c.textMuted,
                            fontSize = 10.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                if (lanRunning) {
                                    lanJob?.cancel()
                                    lanRunning = false
                                } else {
                                    lanHosts.clear()
                                    lanProgress = 0f
                                    lanRunning = true
                                    lanJob = scope.launch {
                                        try {
                                            DiagnosticsEngine.sweepSubnet(
                                                subnetCidr = subnetInput,
                                                gatewayIp = linkInfo.gateway,
                                                selfIp = linkInfo.localIpv4,
                                                onProgress = { done, total ->
                                                    lanProgress = done.toFloat() / total.coerceAtLeast(1)
                                                },
                                                onHostFound = { h ->
                                                    launch {
                                                        lanHosts.add(h)
                                                        lanHosts.sortBy { CidrCalculator.ipv4ToLong(it.ip) ?: 0L }
                                                    }
                                                }
                                            )
                                        } catch (_: CancellationException) {
                                        } finally {
                                            lanRunning = false
                                        }
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = if (lanRunning) c.fault else c.primary),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (lanRunning) "Stop Sweep" else "Sweep Subnet",
                                color = if (lanRunning) Color.White else Color(0xFF00141A),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (lanRunning || lanProgress > 0f) {
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { lanProgress },
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                                color = c.primary,
                                trackColor = c.surfaceElevated
                            )
                        }
                    }
                }
                item { SectionHeader("Discovered Hosts (${lanHosts.size})") }
                items(lanHosts, key = { it.ip }) { host ->
                    NocCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        host.ip,
                                        color = c.textPrimary,
                                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    )
                                    if (host.isGateway) StatusPill("GW", c.warning)
                                    if (host.isSelf) StatusPill("YOU", c.primary)
                                }
                                if (host.hostname.isNotBlank()) {
                                    Text(host.hostname, color = c.textMuted, fontSize = 11.sp, maxLines = 1)
                                }
                                if (host.openPorts.isNotEmpty()) {
                                    Text("Open: ${host.openPorts.joinToString(", ")}", color = c.healthy, fontSize = 10.sp)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { onJumpDiag(host.ip, 0) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) { Text("Ping", fontSize = 11.sp) }
                                OutlinedButton(
                                    onClick = { onJumpDiag(host.ip, 2) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) { Text("Ports", fontSize = 11.sp) }
                            }
                        }
                    }
                }
            }

            1 -> {
                item {
                    NocCard {
                        OutlinedTextField(
                            value = cidrInput,
                            onValueChange = { cidrInput = it },
                            label = { Text("IPv4 / Prefix (e.g. 10.20.0.0/22)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (!cidrResult.valid) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(cidrResult.error, color = c.fault, fontSize = 12.sp)
                        }
                    }
                }
                if (cidrResult.valid) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CopyableTile("Network", cidrResult.networkAddress, { ShareUtils.copyToClipboard(context, "Network", cidrResult.networkAddress) }, Modifier.weight(1f), c.primary)
                                CopyableTile("Broadcast", cidrResult.broadcastAddress, { ShareUtils.copyToClipboard(context, "Broadcast", cidrResult.broadcastAddress) }, Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CopyableTile("Subnet Mask", cidrResult.subnetMask, { ShareUtils.copyToClipboard(context, "Mask", cidrResult.subnetMask) }, Modifier.weight(1f))
                                CopyableTile("Wildcard", cidrResult.wildcardMask, { ShareUtils.copyToClipboard(context, "Wildcard", cidrResult.wildcardMask) }, Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CopyableTile("First Usable", cidrResult.firstUsable, { ShareUtils.copyToClipboard(context, "First IP", cidrResult.firstUsable) }, Modifier.weight(1f), c.healthy)
                                CopyableTile("Last Usable", cidrResult.lastUsable, { ShareUtils.copyToClipboard(context, "Last IP", cidrResult.lastUsable) }, Modifier.weight(1f), c.healthy)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CopyableTile("Usable Hosts", String.format(Locale.US, "%,d", cidrResult.usableHosts), { ShareUtils.copyToClipboard(context, "Hosts", cidrResult.usableHosts.toString()) }, Modifier.weight(1f))
                                CopyableTile("Type / Class", "${cidrResult.addressType}", { ShareUtils.copyToClipboard(context, "Type", cidrResult.addressType) }, Modifier.weight(1f))
                            }
                        }
                    }
                    item {
                        NocCard(elevated = true) {
                            Text("32-BIT BINARY MASK", color = c.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                cidrResult.binaryMask,
                                color = c.primary,
                                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
                            )
                            if (cidrResult.splits.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedButton(onClick = { showSplits = !showSplits }, modifier = Modifier.fillMaxWidth()) {
                                    Text(if (showSplits) "Hide ÷4 Subnets" else "SPLIT ÷4 (VLSM Subnets)", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    if (showSplits) {
                        items(cidrResult.splits, key = { it.cidr }) { s ->
                            NocCard {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(s.cidr, color = c.primary, style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                                    Text("${s.usableHosts} usable", color = c.textMuted, fontSize = 11.sp)
                                }
                                Text("${s.firstUsable} – ${s.lastUsable} (bcast ${s.broadcast})", color = c.textPrimary, style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp))
                            }
                        }
                    }
                }
            }

            2 -> {
                item {
                    NocCard {
                        OutlinedTextField(
                            value = dnsDomain,
                            onValueChange = { dnsDomain = it },
                            label = { Text("Domain Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("A", "AAAA", "MX", "TXT").forEach { t ->
                                FilterChip(selected = dnsType == t, onClick = { dnsType = t }, label = { Text(t, fontSize = 11.sp) })
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("NS", "CNAME", "SOA", "PTR").forEach { t ->
                                FilterChip(selected = dnsType == t, onClick = { dnsType = t }, label = { Text(t, fontSize = 11.sp) })
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                dnsLoading = true
                                dnsNote = ""
                                scope.launch {
                                    val (recs, note) = DiagnosticsEngine.lookupDns(dnsDomain, dnsType)
                                    dnsRecords = recs
                                    dnsNote = note
                                    dnsLoading = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = c.primary),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !dnsLoading
                        ) {
                            Text(if (dnsLoading) "Querying..." else "Lookup $dnsType Record", color = Color(0xFF00141A), fontWeight = FontWeight.Bold)
                        }
                        if (dnsNote.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(dnsNote, color = c.warning, fontSize = 11.sp)
                        }
                    }
                }
                items(dnsRecords) { rec ->
                    NocCard(
                        onClick = { ShareUtils.copyToClipboard(context, "${rec.type} Record", rec.data) }
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            StatusPill(rec.type, c.primary)
                            Text("TTL ${rec.ttl}s · ${rec.source}", color = c.textMuted, fontSize = 10.sp)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            rec.data,
                            color = c.textPrimary,
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }

            3 -> {
                item {
                    NocCard {
                        OutlinedTextField(
                            value = wolMac,
                            onValueChange = { wolMac = it },
                            label = { Text("Target MAC Address") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = wolBroadcast,
                                onValueChange = { wolBroadcast = it },
                                label = { Text("Broadcast IP") },
                                singleLine = true,
                                modifier = Modifier.weight(1.6f)
                            )
                            OutlinedTextField(
                                value = wolPort,
                                onValueChange = { wolPort = it },
                                label = { Text("UDP Port") },
                                singleLine = true,
                                modifier = Modifier.weight(0.9f)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    val res = DiagnosticsEngine.sendWakeOnLan(
                                        macInput = wolMac,
                                        broadcastIp = wolBroadcast,
                                        port = wolPort.toIntOrNull() ?: 9
                                    )
                                    wolStatus = res.getOrElse { "Error: ${it.message}" }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = c.healthy),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = Color(0xFF001A10))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Send Magic Packet (UDP)", color = Color(0xFF001A10), fontWeight = FontWeight.Bold)
                        }
                        if (wolStatus.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                wolStatus,
                                color = if (wolStatus.startsWith("Error")) c.fault else c.healthy,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                item {
                    val pkt = magicPacketPair.first
                    NocCard(elevated = true) {
                        SectionHeader("102-Byte Magic Packet Hex Dump")
                        if (pkt != null) {
                            val hexDump = DiagnosticsEngine.formatMagicPacketHex(pkt)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(c.background)
                                    .clickable { ShareUtils.copyToClipboard(context, "WoL Hex", hexDump) }
                                    .padding(10.dp)
                            ) {
                                Text(
                                    hexDump,
                                    color = c.primary,
                                    style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 14.sp)
                                )
                            }
                        } else {
                            Text(magicPacketPair.second, color = c.fault, fontSize = 12.sp)
                        }
                    }
                }
            }

            4 -> {
                item {
                    NocCard {
                        SectionHeader("Transfer Time Calculator")
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = fileSizeInput,
                            onValueChange = { fileSizeInput = it },
                            label = { Text("Payload Size") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            unitLabels.forEachIndexed { idx, label ->
                                FilterChip(
                                    selected = unitIdx == idx,
                                    onClick = { unitIdx = idx },
                                    label = { Text(label, fontSize = 11.sp) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = linkSpeedInput,
                                onValueChange = { linkSpeedInput = it },
                                label = { Text("Link (Mbps)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = overheadInput,
                                onValueChange = { overheadInput = it },
                                label = { Text("Overhead %") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(c.surfaceElevated)
                                .padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    transferEst.formattedDuration,
                                    color = c.primary,
                                    style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    "Effective throughput: ${String.format(Locale.US, "%.1f Mbps", transferEst.effectiveMbps)}",
                                    color = c.textMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
                item {
                    NocCard(elevated = true) {
                        SectionHeader("Export Diagnostic Snapshot")
                        Text(
                            "Share a structured JSON snapshot of the active interface, IP/CIDR, gateway, DNS servers, and Wi-Fi link parameters.",
                            color = c.textMuted,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                val report = JSONObject().apply {
                                    put("app", "NetPulse Android")
                                    put("timestamp", ShareUtils.nowTimestamp())
                                    put("transport", linkInfo.transportLabel)
                                    put("connected", linkInfo.connected)
                                    put("interface", linkInfo.interfaceName)
                                    put("ssid", linkInfo.ssid)
                                    put("bssid", linkInfo.bssid)
                                    put("rssiDbm", linkInfo.rssiDbm)
                                    put("channel", linkInfo.channel)
                                    put("frequencyMhz", linkInfo.frequencyMhz)
                                    put("linkSpeedMbps", linkInfo.linkSpeedMbps)
                                    put("localIpv4", linkInfo.localIpv4)
                                    put("prefixLength", linkInfo.prefixLength)
                                    put("localIpv6", linkInfo.localIpv6)
                                    put("gateway", linkInfo.gateway)
                                    put("dhcpServer", linkInfo.dhcpServer)
                                    put("mtu", linkInfo.mtu)
                                    put("dnsServers", JSONArray(linkInfo.dnsServers))
                                }.toString(2)
                                ShareUtils.shareText(context, "NetPulse Diagnostic Snapshot", report, "application/json")
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = c.primary),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, tint = Color(0xFF00141A))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share JSON Snapshot", color = Color(0xFF00141A), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}
