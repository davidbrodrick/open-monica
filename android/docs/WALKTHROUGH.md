# MoniCA Android — Visual Walkthrough

Screenshots of the MoniCA Android client running on an Android emulator (`medium_phone`), connected to both the built-in ATCA demo server and a live MoniCA server over TCP port `8051`.

## Point Tables & Source Toggles

Live monitor point values update on a configurable polling interval with a sticky **Point** column, horizontally scrollable **Source** columns, **Units**, section spacer rows, alarm highlighting, and stale-data dimming. In **Configure Point Table**, individual sources can be toggled on or off (greyed out) without removing them from the table definition.

| Point Table | Configure Point Table (Source Toggles) |
| :---: | :---: |
| <img src="screenshots/01_tables.png" alt="Point Table screen" width="280" /> | <img src="screenshots/08_table_editor_sources.png" alt="Configure Point Table dialog with ca02 and ca05 toggled off" width="280" /> |

---

## Hierarchical Points Browser

Monitor points are grouped across sources and organized into a collapsible, period-delimited accordion tree (similar to the desktop Java GUI). Searching automatically filters and expands matching branches. Leaf nodes show the final segment of the point name, its sources, and one-tap **Add to Table** and **Plot** buttons.

| Top-Level Categories | Expanded Accordion (`environment → ambient_temps`) | Add Point to Table |
| :---: | :---: | :---: |
| <img src="screenshots/09_points_accordion_collapsed.png" alt="Collapsed Points accordion" width="260" /> | <img src="screenshots/10_points_accordion_expanded.png" alt="Expanded Points accordion" width="260" /> | <img src="screenshots/06_add_to_table.png" alt="Add to Table dialog" width="260" /> |

---

## Time Series Graphs

Multi-series plots rendered on Jetpack Compose `Canvas` with per-source colors, dashed horizontal threshold markers, UTC time axis, `5m`/`15m`/`1h`/`6h`/`24h` time-span presets, **Live / Paused** toggle, plot style switching, and touch crosshair scrubbing. Plotting a point from the **Points** tab overlays all of its sources automatically.

| Multi-Source Live Plot (6 Antennas) | Overlaid Traces & Threshold Marker |
| :---: | :---: |
| <img src="screenshots/07_all_sources_graph.png" alt="Multi-source Time Series graph of misc.dryair.VapourPressure across ca01-ca06" width="280" /> | <img src="screenshots/02_graphs.png" alt="Time Series graph with Alarm High threshold marker" width="280" /> |

---

## Server Manager

Connect directly to any MoniCA server's ASCII socket interface (`host:port`, default `8051`) or switch to the built-in simulated ATCA observatory. Saved servers can be added, edited (with numeric port validation `1–65535`), or deleted.

| Server List & Status | Edit Server Dialog |
| :---: | :---: |
| <img src="screenshots/04_servers.png" alt="Server Manager screen" width="280" /> | <img src="screenshots/05_edit_server.png" alt="Edit MoniCA Server dialog" width="280" /> |
