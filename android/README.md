# MoniCA Android Client

A native Android client (Kotlin + Jetpack Compose + Material 3) for **MoniCA** (Monitoring and Control for Radio Observatories), mirroring the core Point Table (`ATPointTable`) and Time Series (`ATTimeSeries`) views from the desktop Java GUI.

> See the **[Visual Walkthrough](docs/WALKTHROUGH.md)** for screenshots of all screens, or **[INSTALL.md](INSTALL.md)** for step-by-step phone installation instructions.

## Features

- **Direct MoniCA Server Connection (ASCII Protocol)**: Connects directly over TCP to MoniCA's built-in `MoniCAServerASCII` interface (default port `8051`, configured via `ASCIIPort` in `monitor-config.txt`) — no separate web proxy or ZeroC Ice mobile runtime required.
- **Exact Binary Atomic Time (BAT) Support**: Implements the same BAT ↔ UTC conversion and `DUTC` leap-second table as `atnf.atoms.time.AbsTime` and `DUTC`, and automatically syncs leap seconds via the server's `leapseconds` command.
- **Built-in Simulated Observatory Demo Mode**: Launches ready to use with a simulated ATCA-style observatory (`ca01`–`ca06` antennas + `site` weather/power points) so you can explore tables and live graphs without a live server.
- **Point Tables (`Tables` tab)**:
  - Sticky point-name column, horizontally scrollable source columns, and units column.
  - Blank spacer rows (`-`) for grouping sections, matching `ATPointTable`.
  - Alarm cell highlighting and stale-data dimming (when sample age exceeds `2 × period`).
  - Configurable polling interval (`1s`, `2s`, `5s`, `10s`) and table editor.
  - Tap any cell to inspect full metadata/BAT timestamp and jump straight to plotting its Time Series.
- **Time Series Graphs (`Graphs` tab)**:
  - Multi-series overlay on an interactive Compose `Canvas` chart.
  - Live rolling window (`since` updates) and Paused/Static historical mode (`between` queries).
  - Time span presets (`5m`, `15m`, `1h`, `6h`, `24h`), plot styles (`Lines`, `Lines & Dots`, `Dots`), discontinuous line breaks on missing data, auto-scale / `0-base` / manual Y-axis limits, alarm point highlights, and dashed horizontal threshold markers.
  - Touch/drag crosshair scrubbing with exact UTC timestamp and per-series readout.
- **Point Browser & Active Alarms (`Points` tab)**: Search all monitor points published by the server, filter by source prefix, view active alarms, and one-tap plot any point.
- **Server Manager (`Servers` tab)**: Save and switch between multiple MoniCA servers (`host:port`) or the built-in demo mode.

## Building & Running

For step-by-step instructions on installing the app onto a physical Android phone (via `adb`, sideloading the APK, or Android Studio), see [INSTALL.md](INSTALL.md).

### Android Studio (Recommended)
1. Open the `android/` directory in **Android Studio** (Ladybug or newer, JDK 17, Android SDK 35).
2. Let Gradle sync download dependencies.
3. Run the `app` configuration on an Android emulator or physical Android device (Android 8.0 / API 26+).

### Command Line (with JDK 17 & Android SDK installed)
```bash
cd android
gradle assembleDebug
gradle testDebugUnitTest
```

### Connecting to a Local MoniCA Server from the Android Emulator
- Start MoniCA server locally with `ASCIIPort 8051` enabled.
- In the app's **Servers** tab, select **Localhost MoniCA (Emulator)** (`10.0.2.2:8051`), or add your MoniCA server's LAN/VPN hostname and port.
