# MoniCA Progressive Web App (PWA)

A zero-build, installable Progressive Web App mirroring the MoniCA Android interface (`Tables`, `Graphs`, `Points`, `Servers`), backed by Apache CGI `monicainterface_json.pl` and a built-in simulated ATCA demo mode.

## Features
- **Point Tables**: Sticky-header live matrix of `<source>.<pointName>` values, spacer rows (`-`), alarm/stale highlighting, configurable poll interval (`1s`–`10s`), and a table editor.
- **Time Series Graphs**: Interactive HTML5 `<canvas>` multi-series plots with `Lines` / `Dots` / `Lines & Dots`, `5m`–`24h` presets, `0-base` toggle, value threshold markers, and touch/mouse crosshair scrubbing.
- **Point Browser**: Searchable hierarchical `<source>.<pointName>` accordion tree with active alarm banner and one-tap **Plot** / **+ Table** actions.
- **Servers & Offline Demo**: Built-in simulated ATCA observatory (`ca01`–`ca06` + `site`) that works offline, plus Apache CGI server profiles persisted in `localStorage`.

## Deployment on Apache
1. Ensure the updated [monicainterface_json.pl](../cgi-bin/monicainterface_json.pl) is installed in your Apache `cgi-bin` directory (e.g. `/cgi-bin/monicainterface_json.pl`) and is executable (`chmod +x`).
2. Copy the contents of `clientlibs/web/pwa/` into your Apache document root (e.g., `/var/www/html/monica/`).
3. Serve over **HTTPS** (required by browsers for Service Worker registration and PWA installation; `localhost` also works for local testing).
4. Open the URL in a browser, switch to the **Servers** tab, and select or edit **Observatory MoniCA (Apache CGI)** with your MoniCA server hostname and CGI path.
