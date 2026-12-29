# 迪车录像 · DiChe Dashcam

Trim multi-camera dashcam recordings on your Android head unit or phone. Scan a QR code to watch or download clips in a mobile browser.

在 Android 车机或手机上按时间剪裁多视角行车录像，扫码就能在手机浏览器里播放和下载。

[简体中文](README.md) · **English**　 ·　 Android 6.0+　 ·　 [MIT](LICENSE)

[**Download v0.14.0 APK**](https://github.com/kawav/DiChe-Dashcam/releases/download/v0.14.0/DiChe-v0.14.0-release.apk)　 ·　 [Release notes and checksums](https://github.com/kawav/DiChe-Dashcam/releases/tag/v0.14.0)　 ·　 [User guide (Chinese)](docs/车机使用说明.txt)

One APK works on both devices. **On v0.13.0, open Settings → Check for updates.** On signed v0.11.0 or v0.12.0 releases, download the APK above and install it over your current version. If you used a debug build, back up important exports and diagnostics outside the app folder, uninstall the debug build, then install this APK and grant folder access again.

## Getting started

[**Watch the full walkthrough · 1 min 23 sec**](https://raw.githubusercontent.com/kawav/DiChe-Dashcam/main/docs/media/diche-demo.mp4) or select the preview below.

[![Choose a recording folder, filter by day, trim camera angles and save clips to your phone](docs/media/overview.gif)](https://raw.githubusercontent.com/kawav/DiChe-Dashcam/main/docs/media/diche-demo.mp4)

| Time | What you’ll see |
| --- | --- |
| 00:00 | Set the recording folder and filter by date or type |
| 00:14 | Preview angles, trim a range, export and check progress |
| 00:39 | Connect your phone and edit a local clip from a folder or gallery |
| 00:55 | Control the head unit from your phone or scan to watch and download in a browser |

This walkthrough uses emulators and synthetic recordings. The final remote and browser segments use v0.10.0 footage. Some controls have since moved.

## Smart connection · v0.14.0

Update both devices to v0.14.0. Open **Connect** on your head unit, then open **Connect** on your Android phone and select the head unit. The network instructions disappear once the devices can reach each other. For the first pairing, tap **Allow** only if the six digits match on both screens.

Select **Remember this device** to reconnect automatically when you reopen Connect on the head unit with the phone app in the foreground. Go to **Settings → Smart connection** to manage trusted devices, turn off automatic connections or run a network check.

## In-app updates

Tap the banner and choose **Download & install**. Minimize the dialog to track progress at the top. The app verifies the APK and opens the system installer. Allow installs from this source if prompted, return to the app and confirm the update in Android.

## Batch deletion

Long-press the first clip, tap Range and choose the last clip.

## Choose how to work

**Before pairing or downloading, connect your phone and head unit in one of three ways.**

1. Use the car’s phone integration feature.
2. Enable the hotspot on the head unit and join it from the phone.
3. Connect both devices to the same Wi-Fi network with device-to-device access.

If discovery fails, scan the Android pairing QR. If the network isolates devices, switch to the car hotspot and search or scan again.

| Task | Steps |
| --- | --- |
| Trim on the head unit | Park first. In Settings, choose the card’s `Recorder` folder. The default folders are `Recorder/Normal` and `Recorder/Event`. You can set each folder separately. |
| Trim on a phone | In local mode, choose a folder or open a video from the gallery. Tap **Open** to switch sources after granting access. |
| Control the head unit from Android | Select the head unit in Connect or scan the pairing QR. The head unit processes your edits. |
| Download to an iPhone or any browser | Share completed clips from Jobs. Scan the download code with the phone camera. Watch or save clips without installing the app. |

Override automatic device detection in Settings. If the phone cannot connect, switch the address on the head unit. Browser downloads use HTTP. Use a trusted network and stop sharing when finished.

## Trim and export

1. **Find a clip.** Open the calendar or drag the time handle on the right. Filter normal and event recordings together or separately. Tap ⓘ for file details.
2. **Set the range.** Tap the picture to play or pause. Drag the handles or set the start and end during playback. Preview speed ranges from 0.1× to 5× and has no effect on export speed.
3. **Choose views.** Leave all views unchecked to keep the original layout. Swipe to preview selected views. For five-view side cameras, 16:9 output and the main camera’s time and vehicle status strip are on by default. The preview reflects both settings.
4. **Export.** Keep the app in the foreground and follow progress in Jobs. Trimming keeps the source and produces silent MP4 files. Android 10 and later save them in `Movies/DiChe_split`. Older versions use the app-specific Movies folder.

| Layout | Available views |
| --- | --- |
| V5IN1H · 3520×1080 | One 1920×1080 main view and four 800×540 side views with optional resizing and status strip |
| EVT grid · 1920×1080 | Four 960×540 quadrants. Check the layout first for ordinary 1080p recordings. |

## Free up storage

**The app cannot restore deleted originals.** Park, stop recording and sharing, and back up important footage.

- **Originals.** Long-press a clip or tap Select. Select all includes eligible clips outside the screen that match your filters. Review the count and size before deleting. The app highlights event recordings and asks once for the whole batch.
- **Exports.** In Jobs, manage completed files by age, size or transfer status. A completed web transfer does not prove that the browser saved the file.
- **Access.** Deleting may require write access to the same folder. Files modified within the last 90 seconds are temporarily unavailable. The app skips changed or unverifiable files. Remote control and browser sharing cannot delete originals.

## Updates and support

The app checks GitHub for a new stable release at startup. You can turn this off or check manually in Settings. Trimming works offline.

Export diagnostics from Settings if something goes wrong. Original footage is excluded by default. Review attachments for license plates, locations, QR codes and personal information before [opening an issue](https://github.com/kawav/DiChe-Dashcam/issues).

[Build and signing guide](docs/README.md) · [Emulator tests](docs/verification-0.14.md) · [Vehicle checklist](docs/实车测试清单.md) · [Windows version](https://github.com/kawav/BYD-Dashcam-Splitter)

Released under the [MIT License](LICENSE). QR codes use [ZXing Core](docs/ZXing-Core.txt).
