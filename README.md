# GRIM iOS Status Bar

iPhone-style replacement for the Android status bar. Android 10+ (`com.grimsystems.iosstatusbar`).

## Install (phone only)
1. Download `GRIM-iOS-Status-Bar.apk`, open it, allow "Install unknown apps".
2. Open the app and follow the Permissions list.
3. Accessibility blocked with "Restricted setting"? App info > three dots > Allow restricted settings.
4. Shizuku: enable Developer options > Wireless debugging, open Shizuku, pair, Start, then Authorise in this app.
5. Turn on **Enable GRIM status bar**. A "GRIM Bar" Quick Settings tile can be added to toggle it.

## Modes
The GRIM bar is always transparent. It appears only after Shizuku confirms Android's icons are hidden,
and needs either the Accessibility overlay or Display over apps.

## Dynamic Island (2.0)
Calls, screen recording, notifications, music, charging and battery warnings, in that priority.
Tapping needs the Accessibility overlay. Recording is detected from the recorder's notification
(needs Notification access) or, with Shizuku, from the media projection service. Android 14 has no
public API for this. The Island is captured in full-screen recordings, not single-app recordings.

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
