package com.netpulse.admin

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netpulse.admin.network.NetworkInfoProvider
import com.netpulse.admin.network.SpeedTestEngine
import com.netpulse.admin.ui.components.StatusPill
import com.netpulse.admin.ui.screens.DiagnosticsScreen
import com.netpulse.admin.ui.screens.HomeScreen
import com.netpulse.admin.ui.screens.SpeedTestScreen
import com.netpulse.admin.ui.screens.ToolsScreen
import com.netpulse.admin.ui.screens.WifiScreen
import com.netpulse.admin.ui.theme.LocalNocColors
import com.netpulse.admin.ui.theme.NetPulseTheme
import kotlinx.coroutines.delay

private enum class NavTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    WIFI("Wi-Fi", Icons.Rounded.Wifi),
    SPEED("Speed", Icons.Rounded.Speed),
    DIAG("Diag", Icons.Rounded.Terminal),
    TOOLS("Tools", Icons.Rounded.Build)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var darkTheme by remember { mutableStateOf(true) }
            NetPulseTheme(darkTheme = darkTheme) {
                NetPulseRoot(
                    darkTheme = darkTheme,
                    onToggleTheme = { darkTheme = !darkTheme }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NetPulseRoot(
    darkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val c = LocalNocColors.current
    val context = LocalContext.current
    val networkProvider = remember { NetworkInfoProvider(context) }
    val speedEngine = remember { SpeedTestEngine(context) }

    var activeTab by remember { mutableStateOf(NavTab.HOME) }
    var linkInfo by remember { mutableStateOf(networkProvider.getActiveLinkInfo()) }
    var diagPresetHost by remember { mutableStateOf<String?>(null) }
    var diagPresetSubTab by remember { mutableStateOf<Int?>(null) }
    var toolsSubTab by remember { mutableStateOf(0) }

    val rxHistoryBps = remember { mutableStateListOf<Float>() }
    val txHistoryBps = remember { mutableStateListOf<Float>() }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        linkInfo = networkProvider.getActiveLinkInfo()
    }

    val requestWifiPerms = {
        val perms = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
        }.toTypedArray()
        permLauncher.launch(perms)
    }

    // Periodic link info + TrafficStats RX/TX throughput sampling
    LaunchedEffect(Unit) {
        var (prevRx, prevTx) = networkProvider.getTrafficBytes()
        var prevTime = System.currentTimeMillis()
        while (true) {
            delay(1000)
            val now = System.currentTimeMillis()
            val dtSec = ((now - prevTime).coerceAtLeast(100L)) / 1000.0
            val (currRx, currTx) = networkProvider.getTrafficBytes()
            val rxBps = (((currRx - prevRx).coerceAtLeast(0L) * 8.0) / dtSec).toFloat()
            val txBps = (((currTx - prevTx).coerceAtLeast(0L) * 8.0) / dtSec).toFloat()
            prevRx = currRx
            prevTx = currTx
            prevTime = now

            rxHistoryBps.add(rxBps)
            txHistoryBps.add(txBps)
            if (rxHistoryBps.size > 32) rxHistoryBps.removeAt(0)
            if (txHistoryBps.size > 32) txHistoryBps.removeAt(0)
            linkInfo = networkProvider.getActiveLinkInfo()
        }
    }

    Scaffold(
        containerColor = c.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.surface),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(if (linkInfo.connected) c.healthy else c.fault)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "NetPulse",
                                color = c.textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (linkInfo.connected) {
                                    "${linkInfo.transportLabel} · ${linkInfo.localIpv4}"
                                } else {
                                    "Disconnected"
                                },
                                color = c.textMuted,
                                fontSize = 10.sp
                            )
                        }
                    }
                },
                actions = {
                    if (linkInfo.isWifi && linkInfo.rssiDbm != null) {
                        StatusPill("${linkInfo.rssiDbm} dBm", c.primary)
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    IconButton(onClick = onToggleTheme) {
                        Icon(
                            imageVector = if (darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "Toggle NOC / Field theme",
                            tint = c.textPrimary
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = c.surface,
                tonalElevation = 0.dp,
                modifier = Modifier.navigationBarsPadding()
            ) {
                NavTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = c.primary,
                            selectedTextColor = c.primary,
                            indicatorColor = c.primary.copy(alpha = 0.14f),
                            unselectedIconColor = c.textMuted,
                            unselectedTextColor = c.textMuted
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            when (activeTab) {
                NavTab.HOME -> HomeScreen(
                    linkInfo = linkInfo,
                    rxHistoryBps = rxHistoryBps.toList(),
                    txHistoryBps = txHistoryBps.toList(),
                    onRefresh = { linkInfo = networkProvider.getActiveLinkInfo() },
                    onRequestPermissions = requestWifiPerms,
                    onJumpPingGateway = { gw ->
                        diagPresetHost = gw
                        diagPresetSubTab = 0
                        activeTab = NavTab.DIAG
                    },
                    onJumpWifi = { activeTab = NavTab.WIFI },
                    onJumpSpeed = { activeTab = NavTab.SPEED },
                    onJumpLan = {
                        toolsSubTab = 0
                        activeTab = NavTab.TOOLS
                    }
                )
                NavTab.WIFI -> WifiScreen(
                    provider = networkProvider,
                    locationGranted = linkInfo.locationPermissionGranted,
                    onRequestPermissions = requestWifiPerms
                )
                NavTab.SPEED -> SpeedTestScreen(speedEngine = speedEngine)
                NavTab.DIAG -> DiagnosticsScreen(
                    gatewayIp = linkInfo.gateway,
                    presetHost = diagPresetHost,
                    presetTab = diagPresetSubTab,
                    onPresetConsumed = {
                        diagPresetHost = null
                        diagPresetSubTab = null
                    }
                )
                NavTab.TOOLS -> ToolsScreen(
                    linkInfo = linkInfo,
                    initialSubTab = toolsSubTab,
                    onJumpDiag = { host, tab ->
                        diagPresetHost = host
                        diagPresetSubTab = tab
                        activeTab = NavTab.DIAG
                    }
                )
            }
        }
    }
}
