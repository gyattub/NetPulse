# NetPulse — Android Network Admin Toolkit (Native Kotlin / Jetpack Compose)

A native Android network administrator toolkit built with **Kotlin**, **Jetpack Compose**, and **Material 3** (Dark NOC theme + Light Field Mode toggle). Every module uses real Android networking APIs instead of mock data.

## Quickest Way to Get an `.apk`

### Option A: Zero-install cloud build (GitHub Actions — ~2 min)
1. Create a new GitHub repository (private or public).
2. Extract this zip and push/upload the contents to the `main` branch (preserving `.github/workflows/build-apk.yml`).
3. Open the **Actions** tab → select **Build NetPulse Debug APK** (it triggers automatically on push to `main`/`master`, or click **Run workflow**).
4. Once green, download **NetPulse-debug-apk** from the run's **Artifacts** section, unzip it, transfer `NetPulse-debug.apk` to your Android phone, and install it.

### Option B: Build locally in Android Studio
1. Open the extracted `NetPulse-Android/` folder in **Android Studio**.
2. Let Gradle sync (uses Gradle `8.9`, AGP `8.7.2`, Kotlin `2.0.21`, `compileSdk 35`, `minSdk 26`, JDK `17`).
3. Click **Build → Build Bundle(s) / APK(s) → Build APK(s)** (or connect your phone with USB debugging and click **Run ▶**).
4. Output APK location: `app/build/outputs/apk/debug/app-debug.apk`.

### Option C: Command line (if Gradle & Android SDK are installed)
```bash
export ANDROID_HOME=/path/to/android-sdk
gradle assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Included Real-Device Modules
1. **Home (Link Overview)**: Live `ConnectivityManager`, `LinkProperties`, `WifiManager`, and `TrafficStats` readout (SSID/BSSID, RSSI dBm, link speed, band/channel, local IPv4/IPv6, prefix, gateway, DNS, DHCP server, MTU, VPN/metered state, live RX/TX sparkline). Tap any tile to copy.
2. **Wi-Fi Analyzer**: Real `WifiManager.startScan()` + `scanResults`, `2.4 / 5 / 6 GHz` filter, Gaussian channel-overlap spectrum canvas, best-channel recommendation, sortable AP cards, and tap-to-open **Signal Walking Meter** bottom sheet with live RSSI trend.
3. **Speed Test**: Real HTTP download/upload throughput test + concurrent latency probe for loaded vs. unloaded delta and **Bufferbloat grade (A+ to F)**, animated arc gauge, configurable endpoint URLs (for pointing at internal mirrors), and persisted test history.
4. **Diagnostics**:
   - **Ping / MTR**: Real ICMP echo via `/system/bin/ping`, Sent/Recv/Loss/Min/Avg/Max/Jitter stats, sparkline, and CSV export via Android share sheet.
   - **Traceroute**: Real TTL-incrementing hop discovery (`ping -t <ttl>`) with reverse DNS lookup and hop waterfall bar.
   - **Port Scanner**: Concurrent coroutine TCP socket scanner (common admin ports or custom range) with safe banner grab.
5. **Tools & LAN**:
   - **LAN Sweep**: Auto-detects active `/24` subnet, sweeps hosts concurrently via ICMP reachability + TCP probe fallback + reverse DNS (note: Android 10+ blocks `/proc/net/arp` MAC table reads for non-system apps).
   - **CIDR / VLSM Calculator**: Real IPv4 math, 32-bit binary mask visualization, and **Split ÷4** subnet generator.
   - **DNS Lookup**: Local resolver (`InetAddress`) + **DNS-over-HTTPS** JSON matrix (`A`, `AAAA`, `MX`, `TXT`, `NS`, `CNAME`, `SOA`, `PTR`).
   - **Wake-on-LAN**: Real 102-byte Magic Packet hex builder + live UDP broadcast sender (`DatagramSocket`).
   - **Transfer Time Calculator** + **Diagnostic Report Export** (`.txt` / `.json` via share sheet).

## Permissions & Android OS Notes
- **Location / Nearby Wi-Fi Devices (`ACCESS_FINE_LOCATION`, `NEARBY_WIFI_DEVICES`)**: Required by Android to read Wi-Fi SSID/BSSID and perform `WifiManager` scans. Device Location toggle must also be ON on most phones.
- **Android Wi-Fi Scan Throttling**: Android limits foreground apps to 4 Wi-Fi scans per 2 minutes unless **Developer Options → Wi-Fi scan throttling** is disabled.
- **Cleartext HTTP (`android:usesCleartextTraffic="true"`)**: Enabled intentionally so admins can benchmark internal HTTP servers/mirrors on LAN.
- **Debug APK Sideloading**: When installing `NetPulse-debug.apk` directly on Android, allow "Install unknown apps" for your file manager/browser.
