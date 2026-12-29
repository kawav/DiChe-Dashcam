# 迪车录像 · DiChe Dashcam

在 Android 车机或手机上剪裁多视角行车录像，扫码就能在手机浏览器里播放和下载。

Trim multi-camera dashcam footage on an Android head unit or phone. Scan a QR code to watch and save clips in a mobile browser.

[简体中文](README.md) · **English**　｜　v0.12.0 · Android 6.0+

> **Upgrading from a debug build? Back up important exports and diagnostics, uninstall the old app, then install the release APK.** This includes the earlier v0.11.0 debug APK. Uninstalling clears settings and app-specific storage. Grant folder access again after installation. You can install this APK over the release-signed v0.11.0 build.

[Build and test guide in Chinese](docs/README.md)

## Choose a workflow

| Goal | What to do |
| --- | --- |
| Trim footage from a dashcam card | On the head unit, grant access to the `Recorder` folder and open a recording. |
| Edit a file on your phone | On Android, select a folder or pick a video from the gallery in local mode. |
| Control the head unit from your phone | Install the same APK on both devices. Scan the pairing code in the Android app. The head unit processes the clip. |
| Save a finished clip | On iPhone or Android, scan the download code with the camera. Play and save the clip in a browser without installing the app. |

Video processing stays on the device. Connect your phone to the car hotspot or put both devices on the same local network. Park before operating the head unit.

## Get the app

The same release-signed APK runs on both devices. Once you have installed this release on the head unit, open the connection screen and scan the app download code with your Android phone. It serves a copy of the installed APK over the local network.

### Local development

Developers can build a separate debug APK on Windows. Install PowerShell 7.2+, JDK 17 or later, Android SDK Platform 36 and Build Tools 36.0.0. From the project root, run

```powershell
pwsh -NoProfile -File .\docs\build.ps1
```

The script downloads and verifies the required tools, generates a synthetic test video, builds the app and checks the APK. Find `DiChe-v0.12.0-debug.apk` in the newly created folder under `dist/`. A build signed with a different debug key may require a fresh installation.

## Find and trim a recording

1. Choose the device role in Settings if automatic detection picks the wrong layout. The main interface supports English, Simplified Chinese and Traditional Chinese. The diagnostic tool is in Chinese.
2. On the head unit, grant folder access to `Recorder`. You can also configure separate folders for normal and emergency clips. With all-files access, the app can look for `Recorder/Normal` and `Recorder/Event` on accessible volumes.
3. Scroll from newest to oldest, drag the right-hand handle to a time, or pick a day on the calendar. A dot marks days with emergency recordings. Toggle normal and emergency filters independently. Tap ⓘ for file details.
4. Open a completed recording. Tap the picture to play or pause. Drag the range handles or set the start and end during playback. Tap **Full clip** to restore the entire range. The 0.1× to 5× speed control affects preview only. Local audio starts muted.
5. Select one or more cameras. Swipe or use the arrows to preview the original and the selected views. Start the export and keep the app in the foreground. The jobs screen shows progress and lets you cancel or open a result.

Exports are **silent MP4 files**. Android 10 and later save them in `Movies/DiChe_split`. Older versions use the app-specific Movies directory. Trimming leaves the source files intact.

### Delete local recordings in batches (v0.12.0)

Filter by day and type, then long-press a clip or tap **Select**. The navigation buttons switch to Cancel, Select all, Range and Delete. Select all includes eligible clips outside the visible screen. Tap Range, then tap the two endpoints in either order. If one clip is selected, it becomes the first endpoint. Review shows only the selected items.

**Deleting originals cannot be undone in the app.** Park, stop recording and sharing, and back up important footage first. Grant write access to the same folder if prompted. The dialog highlights the event count. A single confirmation covers the whole batch. Clips modified within the past 90 seconds are temporarily unavailable. Changed or unverifiable files are skipped. Stopping a batch only cancels remaining operations. Separate exports are managed under Jobs. Remote control and web sharing do not expose original deletion.

## Camera layouts

| Source | Available views | Output per view |
| --- | --- | --- |
| V5IN1H, 3520×1080 | Main view and four tiles on the right | 1920×1080 main view, secondary views as listed below |
| EVT, 1920×1080 | Four quadrants | 960×540 |

Check the preview before splitting a regular 1080p file. The app also offers quadrant controls for that resolution.

**Clear all camera selections** to trim the full frame. The app copies the video track when the start is a keyframe and the output passes validation. Otherwise it re-encodes the clip. A device that cannot encode 3520×1080 may fall back to 1760×540.

Both options below are on by default and affect only secondary views in five-camera recordings. The preview updates as you toggle them.

| Stretch to 16:9 | Include time and vehicle status | Result |
| --- | --- | --- |
| On | On | 1920×1080 with a 96-pixel strip above the picture |
| On | Off | 1920×1080, stretched to fill |
| Off | On | 800×580 with a 40-pixel strip |
| Off | Off | 800×540 |

The strip comes from the top of the main view in the same frame. It can include a small part of the scene. You can use it even when exporting a secondary view alone.

## Share and control

- **Browser download** — Select finished clips on the head unit and share them. Scan the code with a phone camera to play, switch or download clips. The page also links to the Android app and this repository.
- **Android remote** — Generate a pairing code on the head unit. Scan it in the phone app or select its image from the gallery. Check the verification code and approve the phone on the head unit. You can browse authorized recordings, preview them at reduced resolution without audio, submit or cancel jobs and save the results.
- **Connection issues** — The app chooses a network address automatically. Try a different address if the phone cannot connect. Some hotspots isolate connected devices.

Remote control uses TLS and checks the head unit certificate against the pairing code. Browser downloads use HTTP. Anyone who can reach the link can fetch the selected clips. Use a trusted network and stop sharing when finished. There is no fixed timeout. Starting another share, changing addresses, losing the network or closing the app can end a session.

## Manage exports and diagnostics

Open the export manager under jobs to filter by age, size or transfer status. A completed browser transfer means the server sent the file. Check the phone before deleting the car copy. The Android app acknowledges a save after verifying and storing the file. Deletion requires confirmation and skips protected or actively shared files.

Both devices can export a diagnostic ZIP from Settings. The archive can contain operation logs, storage statistics, system details and any optional screenshots, clips or attachments you select. Review the contents before sharing. Keep private recordings, codes and diagnostic archives out of public issues and commits.

## About and updates

The bottom of Settings links to the project overview, credits and offline licenses. Tap a link to open it or hold to copy.

At launch the app checks GitHub once for the latest stable release. The request includes no recordings, paths, diagnostic logs or device IDs. Editing works offline. Tap the banner to read release notes, download a matching APK in your browser or skip that version. A manual check still shows skipped versions. If there is no matching APK, the app offers the release page instead.

## Development

The app uses Java 17, Android media APIs and ZXing. FFmpeg generates and verifies test footage on the development computer. After preparing dedicated emulators, run `pwsh -NoProfile -File .\docs\test-all.ps1 -Visible` for a two-device regression test. This installs test builds.

[Build and testing guide (Chinese)](docs/README.md) · [In-car checklist (Chinese)](docs/实车测试清单.md) · [Windows project](https://github.com/kawav/BYD-Dashcam-Splitter)

## License

Original DiChe Dashcam code is available under the [MIT License](LICENSE). QR features use ZXing Core 3.5.3. See [third-party notices](docs/ZXing-Core.txt). Development tools and third-party components retain their respective licenses.
