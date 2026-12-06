# Installing MoniCA on an Android Phone

This guide covers how to install the MoniCA Android client on a physical Android phone and connect it to a MoniCA server.

## Requirements

- **Android phone** running **Android 8.0 (Oreo / API 26)** or newer.
- **Network access** from the phone to your MoniCA server's ASCII TCP port (configured as `ASCIIPort` in `monitor-config.txt`, default **`8051`**), e.g., on the same Wi-Fi/LAN or over your site VPN.
  - You can still explore the app offline using the built-in **Simulated ATCA Observatory (Demo)** server.

---

## Building the APK (if not already built)

If you do not already have `app-debug.apk`, build it from the `android/` directory:

```bash
cd android
./gradlew assembleDebug
```

The APK will be generated at:

```text
android/app/build/outputs/apk/debug/app-debug.apk
```

---

## Option 1: Install via USB (`adb`) — Recommended for Developers

1. **Enable Developer Options on your phone:**
   - Open **Settings → About phone**.
   - Tap **Build number** 7 times until you see *"You are now a developer!"*.
2. **Enable USB Debugging:**
   - Open **Settings → System → Developer options** (or **Settings → Developer options**).
   - Turn on **USB debugging**.
3. **Connect your phone** to your computer with a USB cable and accept the *"Allow USB debugging?"* prompt on the phone.
4. **Verify the connection and install the APK:**

   ```bash
   adb devices
   adb install -r android/app/build/outputs/apk/debug/app-debug.apk
   ```

   *(If you use the Google `android` CLI instead of `adb`, you can run:)*

   ```bash
   android install --apks=android/app/build/outputs/apk/debug/app-debug.apk
   ```

5. Open the **MoniCA** app from your phone's app drawer.

---

## Option 2: Sideload the APK Directly on the Phone (No `adb` Needed)

1. Copy `android/app/build/outputs/apk/debug/app-debug.apk` onto your phone (via USB file transfer, email, Google Drive, or a local web server).
2. On your phone, open the **Files** app and tap **`app-debug.apk`**.
3. If prompted that your browser/Files app is not allowed to install unknown apps:
   - Tap **Settings** in the prompt.
   - Toggle **Allow from this source** on.
   - Press Back and tap **Install**.
4. Tap **Open** once installation finishes.

> **Note:** Because `app-debug.apk` is signed with a local debug key, Google Play Protect may ask you to confirm installation (*"Install anyway"*). For wider team distribution, build a signed release APK in Android Studio (**Build → Generate Signed App Bundle / APK**).

---

## Option 3: Install from Android Studio

1. Open the `android/` folder in **Android Studio**.
2. Connect your phone via USB (with **USB debugging** enabled) or **Wireless debugging** (**Developer options → Wireless debugging**).
3. Select your phone in the device dropdown at the top of Android Studio.
4. Click **Run** (`Shift+F10` / `Ctrl+R`).

---

## Connecting to Your MoniCA Server

1. Launch **MoniCA** on your phone. It starts connected to **Simulated ATCA Observatory (Demo)** so you can immediately verify Point Tables and Time Series graphs.
2. Tap the **Servers** tab at the bottom right.
3. Tap **Add Server** and enter:
   - **Display Name** (e.g., `ATCA Narrabri`)
   - **Hostname or IP** (e.g., `monhost.example.org` or `192.168.1.50`)
   - **ASCII Port** (`8051` by default, matching `ASCIIPort` on your MoniCA server)
4. Tap **Connect**. Once the status dot next to the server name turns green, switch to **Points**, **Tables**, or **Graphs** to view live data.
5. You can edit or remove any saved server at any time using the edit/delete buttons on its card.

## Troubleshooting

- **Connection refused / timed out:**
  - Verify `ASCIIPort` (default `8051`) is enabled and reachable from the phone's network or VPN.
  - Check that any host firewall on the MoniCA server allows inbound TCP connections on that port.
- **`adb devices` shows `unauthorized`:**
  - Unlock your phone screen and tap **Allow** on the USB debugging authorization dialog.
- **Updating an existing install fails with signature mismatch:**
  - Uninstall the previous version of MoniCA on the phone before installing an APK signed with a different key.
