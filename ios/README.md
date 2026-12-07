# MoniCA iOS Client

A native iOS client (Swift + SwiftUI + `Network.framework`, iOS 16+) for **MoniCA** (Monitoring and Control for Radio Observatories), providing feature parity with the [Android client](../android/README.md) and mirroring the core Point Table (`ATPointTable`) and Time Series (`ATTimeSeries`) views from the desktop Java GUI.

> See **[INSTALL.md](INSTALL.md)** for step-by-step instructions to build and install the app onto an iPhone or iPad via Xcode.

## Features

- **Direct MoniCA Server Connection (ASCII Protocol)**: Uses Apple's `Network.framework` (`NWConnection`) inside a Swift `actor` to connect directly over TCP to `MoniCAServerASCII` (default port `8051`) — zero third-party dependencies.
- **Exact Binary Atomic Time (BAT) Support**: Matches `atnf.atoms.time.AbsTime` and `DUTC`, automatically syncing leap seconds via `leapseconds`.
- **Built-in Simulated Observatory Demo Mode**: Launches ready to use with a simulated ATCA-style observatory (`ca01`–`ca06` + `site` weather/power points).
- **Point Tables (`Tables` tab)**:
  - Sticky `Point` column, horizontally scrollable `Source` columns, and `Units`.
  - Blank spacer rows (`-`), alarm cell highlighting, and stale-data dimming (`age > 2 × period`).
  - Toggleable **Visible Sources** buttons in the table editor to hide/restore columns without removing them.
  - Tap any cell to inspect details and one-tap **Plot Time Series**.
- **Time Series Graphs (`Graphs` tab)**:
  - Interactive multi-series SwiftUI `Canvas` chart with `Lines` / `Lines & Dots` / `Dots`, discontinuous line breaks, alarm highlights, and dashed horizontal threshold markers.
  - Live rolling mode (`since`) and Paused historical mode (`between`), `5m`/`15m`/`1h`/`6h`/`24h` presets, `0-base` toggle, and drag crosshair scrubbing.
- **Hierarchical Points Browser (`Points` tab)**:
  - Search bar + collapsible, period-delimited accordion tree (`environment` → `weather` → `temp`), auto-expanding while searching.
  - Leaf nodes display the final segment name and sources, with one-tap **Add to Table** (existing or new table, all sources) and **Plot** (one line per source).
  - Active alarms summary card at the top.
- **Server Manager (`Servers` tab)**: Add, edit, delete, and switch between custom MoniCA servers (`host:port`, numeric keyboard with `1–65535` port validation) or Demo Mode.

## Building & Testing (macOS + Xcode 15+)

1. Open `ios/MoniCA.xcodeproj` in **Xcode** (or run `xcodegen generate` in `ios/` using `project.yml`).
2. Select an iOS Simulator (e.g. iPhone 16) or your connected iPhone.
3. Press **⌘R** to build and run, or **⌘U** to run unit tests (`MoniCATests`).
