# Installing MoniCA on an iPhone or iPad

Because iOS apps must be compiled and signed on macOS with Xcode, you will need a Mac to build and deploy the app to your device.

## Requirements

- **Mac** with **Xcode 15 or newer** (free from the Mac App Store).
- **iPhone or iPad** running **iOS 16.0 or newer**.
- **Apple ID** (a free personal Apple ID is enough to install on your own phone; a paid Apple Developer account is only needed for 1-year signing or TestFlight distribution).
- **Network / VPN access** from your iPhone to your MoniCA server's `ASCIIPort` (default **`8051`**).

---

## Step-by-Step Installation via Xcode

1. **Open the project on your Mac:**
   - Open `ios/MoniCA.xcodeproj` in Xcode.
   - *(Alternatively, if you have `xcodegen` installed, run `cd ios && xcodegen generate` and open the generated project.)*
2. **Configure Signing:**
   - Click the **MoniCA** project in the left navigator, select the **MoniCA** target, and open the **Signing & Capabilities** tab.
   - Check **Automatically manage signing** and choose your **Team** (your Apple ID).
   - If Xcode says the bundle identifier is unavailable, change **Bundle Identifier** to something unique (e.g., `au.csiro.atnf.monica.yourname`).
3. **Connect your iPhone:**
   - Connect your iPhone to the Mac with a USB cable and tap **Trust** on the iPhone if prompted.
   - On iOS 16+, enable **Developer Mode** on your iPhone: **Settings → Privacy & Security → Developer Mode → On** (requires a quick reboot).
   - Select your iPhone from the device selector at the top of Xcode.
4. **Build and Install:**
   - Press **⌘R** (or click the Play button). Xcode will compile, sign, and launch **MoniCA** on your phone.
   - If iOS shows *"Untrusted Developer"*, go to **Settings → General → VPN & Device Management**, tap your Apple ID under Developer App, and tap **Trust**.
5. **Allow Local Network Access:**
   - The first time you connect to a LAN/observatory MoniCA server, iOS will prompt *"MoniCA would like to find and connect to devices on your local network"* — tap **Allow**.

---

## Connecting to Your MoniCA Server

1. Open **MoniCA** (it starts in **Simulated ATCA Observatory (Demo)** mode).
2. Tap the **Servers** tab → **Add Server**.
3. Enter your MoniCA server's **Display Name**, **Hostname or IP**, and **ASCII Port** (`8051` by default), then tap **Connect**.

> **Note on Free Apple ID Signing:** Apps installed with a free personal Apple ID expire after 7 days and can be refreshed by pressing **⌘R** in Xcode again. With a paid Apple Developer account, you can distribute via **TestFlight** to your team without needing USB cables.
