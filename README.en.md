# 迪车录像 · DiChe Dashcam

在比亚迪 Android 车机或手机上剪裁单视角、四向和五向行车录像，扫码就能在手机浏览器里播放和下载。

Trim single- and multi-camera dashcam recordings on your BYD Android head unit or phone. Scan a QR code to watch or download clips in a mobile browser.

[简体中文](README.md) · **English** · Android 6.0+ · [MIT](LICENSE)

[**Download the latest signed APK**](https://github.com/kawav/DiChe-Dashcam/releases/latest) · [v0.16.0 update tests in Chinese](docs/verification-0.16.md)

The same APK runs on both devices. This guide describes v0.17.1. Check the release page for the available version. When moving from a debug build, back up your exports and diagnostics outside the app folder before uninstalling it. Install the signed APK and grant access again.

## Video walkthrough

[**Watch the 54-second demo**](https://raw.githubusercontent.com/kawav/DiChe-Dashcam/main/docs/media/diche-demo.mp4) · Recorded on two Android emulators with synthetic footage.

[![Manage three recording sources and trim a camera view](docs/media/overview.gif)](https://raw.githubusercontent.com/kawav/DiChe-Dashcam/main/docs/media/diche-demo.mp4)

| Time | Action |
| --- | --- |
| 00:00 | Toggle recording sources and filter sentry clips |
| 00:12 | Preview single-camera and four-camera recordings |
| 00:22 | Export one of five views with the status bar and audio |
| 00:34 | Trim a silent clip remotely and download it to the phone |

## Open a recording

Park before using the head unit. Switch device roles in Settings if needed.

- **Folder access only** — Tap **Allow Recorder** for normal and locked clips. Open `Recorder` on the dashcam SD card and tap **Use this folder → Allow**. For sentry clips, use **Allow SentryMode** separately. Either folder works on its own. Tap **Browse clips** after scanning, or **Custom folder** to set a different path for one category.
- **All files access** — Grant permission in Android settings. The app looks for `Recorder/Normal`, `Recorder/Event` and `SentryMode/EVT`. Custom paths remain in place until you restore automatic selection.
- **Source switches** — Each authorized source starts enabled. All files access enables all three by default. Turning off a source stops scanning and preserves your files and permissions. The app remembers this choice. Use Settings to turn sources back on.
- **Local phone editing** — Open a folder or pick a video from your gallery without connecting to a car.

## Trim and export

Filter by date and recording type or drag the timeline on the right. Tap the preview to play or pause. Adjust the handles or set the start and end while watching. Playback speed and preview volume only affect the preview.

| Layout | Export options |
| --- | --- |
| Single camera, 1920×1080 | Trim the full frame. Camera controls stay hidden. |
| Four cameras, 1920×1080 | Export any of the four 960×540 views. |
| Five cameras, 3520×1080 | Export the 1920×1080 main view or any of the four 800×540 auxiliary views. |

For 1080p files the app samples frames to distinguish a single view from a grid. Dark frames or indistinct seams can cause mistakes. Correct the layout in file details on the device holding the original.

Select multiple views for separate files or clear all views to keep the original layout. Auxiliary views on five-camera recordings default to 16:9 with the main time and vehicle status bar. **Export audio** defaults to on for supported AAC tracks. Uncheck it to mute. Without audio, only this option is disabled and trimming still works.

Keep the app in the foreground. Check Tasks for progress. Exports go to `Movies/DiChe_split` on Android 10 and newer, or to the app's Movies directory on older versions.

## Connect a phone

Use the vehicle's phone link, join its hotspot, or connect both devices to a Wi-Fi network that allows local traffic.

- **Android remote** — Open Connect on both devices. Select the vehicle or scan its pairing code. Match the six digits before approving. Remember the device for automatic reconnection. Choose a clip, submit it to the head unit and download the result in Tasks. Use matching app versions for all features.
- **Saved connections** — Expand the list at the top of Connect to see each device, status, last local address and connection time. Remembered devices exchange names. Each side adds a stable six-character random suffix. Deleting a pairing disconnects that device and requires pairing again. The other device’s list and system Wi-Fi settings stay unchanged.
- **Browser or iPhone** — Share an export in Tasks and scan the QR code to watch or download it. Use a trusted network for local HTTP sharing and stop sharing when finished.
- **Troubleshooting** — Try the vehicle hotspot, switch the sharing address or check network diagnostics in Settings.

## Storage, updates and support

Long-press a recording to select multiple originals. Select all includes off-screen matches. Review the selection before confirming permanent deletion. Locked and sentry clips are highlighted. The app skips recent or changed files. Manage exports separately in Tasks.

Startup checks use the [version manifest](version.json) and fall back to GitHub Releases. Results are cached for six hours. If both sources fail, existing update reminders are retained. Settings show the last successful check. A manual check always requests fresh data. Download an update in the app and confirm installation in Android after verification. Offline editing works without an update check.

Review diagnostic exports for private details before opening an [issue](https://github.com/kawav/DiChe-Dashcam/issues). Original videos are excluded by default.

[Build and signing instructions](docs/README.md) · [Windows version](https://github.com/kawav/BYD-Dashcam-Splitter) · [ZXing Core](docs/ZXing-Core.txt)
