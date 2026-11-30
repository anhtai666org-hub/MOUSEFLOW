# MOUSEFLOW

Cross-device mouse sharing prototype for Android TV Box and Android phone.

## Target devices

- Host: Android 11 TV Box (FPT Play Box H650 target)
- Client: Android 10 phone (OPPO CPH1911 target)

## Current prototype

This repository contains two Android applications:

- **MOUSEFLOW Host**: registers the Android Bluetooth HID Device profile and attempts to send mouse reports to a paired phone.
- **MOUSEFLOW Client**: pairing instructions and prototype status screen.

The initial host prototype captures relative mouse movement only while its test area has pointer capture. It is not yet seamless edge-to-edge switching and does not yet capture mouse input globally across other TV Box apps.

## Compatibility note

Bluetooth HID Device support depends on the TV Box firmware and Bluetooth stack. The app checks whether the profile can be opened and whether HID registration succeeds. If the manufacturer firmware does not expose HID Device support, this prototype cannot forward mouse input using this method.

Wi-Fi LAN discovery and edge-transition logic are planned for a later phase. Bluetooth HID is intended to deliver actual system mouse input on the phone; Android Accessibility gestures alone do not create a system-wide mouse pointer.

## Build

GitHub Actions builds both debug APKs on pushes to `main`, pull requests, and manual workflow runs.

Download the `mouseflow-debug-apks` artifact from the workflow run.

Build tasks:

```bash
gradle :host:assembleDebug :client:assembleDebug
```

## Modules

- `:host` - Android 9+ Bluetooth HID Device prototype
- `:client` - Android 10+ companion app

## License

MIT
