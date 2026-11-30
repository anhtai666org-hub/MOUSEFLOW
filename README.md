<div align="center">

<img src="1796026607131.png" alt="MOUSEFLOW BETA" width="88" />

# MOUSEFLOW

Cross-device mouse sharing prototype for an Android TV Box and Android phone over the same Wi-Fi network.

## Current implementation (0.2.0)

Two Android applications are built by GitHub Actions:

- **Host (TV Box):** opens a TCP server on port 24816, displays its LAN IP, captures relative mouse movement while its own control area has Android pointer capture, and forwards movement/click/scroll packets to the phone.
- **Client (phone):** connects to the Host IP, uses an Android AccessibilityService to draw a small pointer overlay and dispatch tap/scroll gestures. Moving the pointer to the far-left edge sends a return command to the Host.

## Setup

1. Connect the TV Box and phone to the same Wi-Fi network.
2. Install `host-debug.apk` on the TV Box and `client-debug.apk` on the phone.
3. Open Host, press **BẬT KẾT NỐI WI-FI**, and note the displayed IP address.
4. On the phone, open Client, enter the TV Box IP, and enable **MOUSEFLOW Pointer** in Android Accessibility settings.
5. Return to Client and press **KẾT NỐI MOUSEFLOW HOST**.
6. On the TV Box, press **BẮT ĐẦU CHUYỂN CHUỘT** and move the mouse inside the large control area.
7. The phone overlay pointer follows movement. Primary click and scroll are forwarded. Move the phone pointer to its far-left edge to send the return command.

## Important limitations

- This is an early LAN prototype, not yet system-wide seamless input sharing.
- Android only lets this app capture the TV Box mouse while MOUSEFLOW Host is foreground and its control area owns pointer capture. It cannot intercept mouse movement globally across other TV Box apps without privileged/system support.
- The phone pointer is an accessibility overlay. Tap and scroll are performed as accessibility gestures, not as a native hardware mouse device. Some apps may restrict accessibility gestures or overlays.
- The Client app must remain alive while connected. Keep it open during the test.
- Both devices must be on the same local network; guest Wi-Fi or router client isolation can block the connection.
- Accessibility permission is powerful. Enable it only for this app and disable it when not using MOUSEFLOW.

## Build

GitHub Actions builds both debug APKs on pushes to `main`, pull requests, and manual workflow runs. Download the `mouseflow-debug-apks` artifact from the workflow run.

Build tasks:

```bash
gradle :host:assembleDebug :client:assembleDebug
```

## Modules

- `:host` - Android TV Box Wi-Fi input host
- `:client` - Android phone overlay pointer and accessibility gesture client

## License

MIT
