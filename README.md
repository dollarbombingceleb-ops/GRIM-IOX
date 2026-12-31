# GRIM iOS Status Bar

iPhone-style replacement for the Android status bar. Android 10+ (`com.grimsystems.iosstatusbar`).

## Install (phone only)
1. Download `GRIM-iOS-Status-Bar.apk`, open it, allow "Install unknown apps".
2. Open the app and follow the Permissions list.
3. Accessibility blocked with "Restricted setting"? App info > three dots > Allow restricted settings.
4. Shizuku: enable Developer options > Wireless debugging, open Shizuku, pair, Start, then Authorise in this app.
5. Turn on **Enable GRIM status bar**. A "GRIM Bar" Quick Settings tile can be added to toggle it.

## Modes
| Granted | Result |
|---|---|
| Accessibility + Shizuku | GRIM bar on top, native icons hidden, transparent background works |
| Accessibility only | Opaque GRIM bar covers the native bar |
| Display over apps + Shizuku | Native icons hidden, GRIM bar in their place; native bar returns on the lock screen |
| Display over apps only | Not possible: Android draws app overlays under the status bar |

## Restoring the Android status bar
Turning the switch off, the tile, or "Restore" undoes everything. A Shizuku-side watchdog restores it
if the app crashes, is force stopped or uninstalled. If Shizuku itself was stopped, reboot the phone.
If Compatibility hiding was used and icons stay missing, run in a Shizuku/ADB shell:
`settings delete secure icon_blacklist` and `cmd statusbar send-disable-flag none`.

## Limits
- No app can remove Android's status bar in every app without root; this hides its icons or covers it.
- Hiding depends on the phone maker honouring `cmd statusbar` flags.
- Automatic contrast follows the system theme, not the pixels behind the bar.
- In accessibility mode the bar can also sit over the notification shade header, and may cover
  Android's camera/microphone indicator dot.
- Cellular bars and Wi-Fi strength are shown only when Android reports them.
- Immersive mode only affects an app's own windows, so it cannot hide the bar globally.

## Build
JDK 17, Android SDK 35, Gradle 8.11.1: `gradle testDebugUnitTest assembleDebug`
(or open in Android Studio). GitHub Actions builds every push to `grim-statusbar` and places the
APK on the `grim-statusbar-apk` branch.
