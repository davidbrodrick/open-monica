# MoniCA Progressive Web App (PWA)

A zero-build, installable Progressive Web App mirroring the MoniCA Android interface (`Tables`, `Graphs`, `Points`, `Servers`), backed by Apache CGI `monicainterface_json.pl`.

## Features
- **Point Tables**: Sticky-header live matrix of `<source>.<pointName>` values, spacer rows (`-`), alarm/stale highlighting, configurable poll interval (`1s`–`10s`), and a table editor.
- **Time Series Graphs**: Interactive HTML5 `<canvas>` multi-series plots with `Lines` / `Dots` / `Lines & Dots`, `5m`–`24h` presets, `0-base` toggle, value threshold markers, and touch/mouse crosshair scrubbing.
- **Point Browser**: Searchable hierarchical `<source>.<pointName>` accordion tree with active alarm banner and one-tap **Plot** / **+ Table** actions.
- **Servers**: Preconfigured with **ATCA** (`monhost-nar.atnf.csiro.au`), **Mopra** (`monhost-mop.atnf.csiro.au`), and **Parkes** (`monhost-pks.atnf.csiro.au`), using `/cgi-bin/obstools/web_monica/monicainterface_json.pl` by default, with custom server profiles persisted in `localStorage`.

## Deployment on Apache
1. Ensure the updated [monicainterface_json.pl](../cgi-bin/monicainterface_json.pl) is installed at `/cgi-bin/obstools/web_monica/monicainterface_json.pl` and is executable (`chmod +x`).
2. Copy the contents of `clientlibs/web/pwa/` into your Apache document root (e.g., `/var/www/html/monica/`).
3. Serve over **HTTPS** (required by browsers for Service Worker registration and PWA installation; `localhost` also works for local testing).
4. Open the URL in a browser; the app connects to **ATCA** by default, and you can switch to **Mopra**, **Parkes**, or custom servers in the **Servers** tab.
