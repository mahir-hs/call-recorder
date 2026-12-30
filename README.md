<p align="center">
  <a href="https://mahir-hs.github.io/call-recorder/"><img src="docs/img/share.png" alt="Open Call Recorder: Pick up. It’s already recording." width="100%"></a>
</p>

<p align="center">
  <a href="https://github.com/mahir-hs/call-recorder/releases/latest/download/open-call-recorder.apk"><img src="https://img.shields.io/badge/Download-APK-ff6b52?style=for-the-badge&logo=android&logoColor=white&labelColor=0d4a3a" alt="Download the APK"></a>
  <a href="https://github.com/mahir-hs/call-recorder/releases"><img src="https://img.shields.io/github/downloads/mahir-hs/call-recorder/open-call-recorder.apk?style=for-the-badge&label=Downloads&color=ff6b52&labelColor=0d4a3a" alt="Total downloads"></a>
  <a href="https://mahir-hs.github.io/call-recorder/"><img src="https://img.shields.io/badge/Visit-Website-b5d9f5?style=for-the-badge&labelColor=0d4a3a" alt="Visit the website"></a>
  <a href="https://github.com/mahir-hs/call-recorder/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/mahir-hs/call-recorder/ci.yml?branch=main&style=for-the-badge&labelColor=0d4a3a" alt="Build status"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-dcefe5?style=for-the-badge&labelColor=0d4a3a" alt="GPL-3.0 license"></a>
</p>

<p align="center">
  A free call recorder for Android. It records your calls automatically and keeps them on your phone.
</p>

<p align="center"><img src="docs/img/wave.svg" alt="" width="100%"></p>

| | |
|---|---|
| 📞 **Automatic** | Saves incoming and outgoing SIM calls with the contact’s name |
| 💬 **Internet calls too** | Records WhatsApp, Messenger, Instagram, Telegram and other calling apps. You can turn this off |
| 🎙️ **Voice recorder** | Record meetings and ideas too, from the app, a home screen widget or the quick settings. Pauses for calls |
| 👤 **You choose who** | Record everyone, or only the people you pick |
| 🔒 **Private** | Goes online only for cloud sync and update checks, and both are off until you turn them on |
| ☁️ **Cloud sync** | Copies recordings to your own WebDAV cloud, such as Nextcloud, when and how you choose. Google Drive is coming |
| 🎯 **Precise wave** | Zoom in to a tenth of a second, bookmark moments, trim and share just one part |
| ⏩ **Skip gaps** | Jumps over long silence while you listen |
| 🔎 **Easy to find** | Stars, notes, search, filters, and a page for each person with all their calls and notes |
| 🧳 **Backup file** | Save everything in one file, for example to Google Drive, and restore it on another phone. Each recording shows whether it is backed up |
| 📁 **Yours to keep** | Can also save recordings to a folder on your phone, where other apps can open them |
| 🌗 **Light and dark** | Follows your phone, or the theme you pick |
| 🔊 **Lifts quiet voices** | Makes the other person louder when they sound faint |
| 🛟 **Crash-safe** | Keeps what was recorded if Android closes the app mid-call, then carries on |
| 🆓 **Really free** | No ads, account, subscription or tracking |
| 📱 **One small app** | 2.2 MB. No root, computer or helper app |

> [!NOTE]
> This is an early version, tested on an Android 16 emulator and not yet on real phones. [Tell us how it works on yours](#help-by-testing-your-phone).

## See it

<p align="center">
  <img src="docs/img/list.webp" alt="List of recorded calls" width="31%">
  <img src="docs/img/player.webp" alt="Playing a recording" width="31%">
  <img src="docs/img/setup.webp" alt="Setup screen" width="31%">
</p>

## Install

1. On your phone, [download `open-call-recorder.apk`](https://github.com/mahir-hs/call-recorder/releases/latest/download/open-call-recorder.apk) (Android 8 or newer).
2. Open it. If Android asks, allow your browser to install apps.
3. In the app, allow the permissions.
4. Turn on the accessibility switch for Open Call Recorder.
5. Allow it to keep running, then make a test call.

There’s a [guide with pictures](https://mahir-hs.github.io/call-recorder/#install) on the website.

<details>
<summary><b>The accessibility switch is greyed out</b></summary>
<br>

Tap it once, then open the app’s **App info**, choose **⋮ > Allow restricted settings**, and try again. Android 13 and newer do this for apps installed outside an app store.
</details>

<details>
<summary><b>Why does it need the accessibility switch?</b></summary>
<br>

Android silences the microphone for ordinary apps during a call, but not for accessibility services. The app cannot read the screen.

To show who an internet call was with, it also receives notifications from a [fixed list of calling apps](app/src/main/java/dev/opencallrecorder/AppCalls.kt) and uses only the ones about calls. Turn off **Record internet calls** in the settings and it receives none.

Some apps add the name a moment later, which accessibility services are not told about. If calls show up without a name, turn on **Names for internet calls** in the settings. This gives the app Android’s notification access, and it still uses only call notifications from the same list.
</details>

## What to expect from the sound

Since Android 10, only apps built into the phone can record the call itself. Every other app, including this one, records through the microphone.

| Call is on | You | The other person |
|---|---|---|
| Speaker | Clear | Usually clear |
| Earpiece | Clear | Depends on the phone: clear, quiet or missing |
| Earphones or Bluetooth | Usually clear | Often missing |

If you cannot hear the other person in a recording, choose another **Microphone mode** in the settings. Which one works best differs from phone to phone. Android often mutes every mode except Voice recognition during a call; the app detects that, switches back, and does not try the muted mode again.

Internet calls are recorded through the microphone too, so the same table applies. Some phones may give silence while another app is in a call. Calls in apps that are not on the list are recorded without a name.

Recordings are in the app's private storage, so **uninstalling the app deletes them**. To keep them, turn on **Also save to a phone folder** in the settings (Android 10 and newer), which copies new recordings to `Recordings/Open Call Recorder`, or `Music/Open Call Recorder` before Android 12. For older recordings, use **Save a copy**, or **Backup and restore** for all of them at once.

In some places you must tell the other person that you are recording. Check the rules where you live.

## Cloud sync

Turn it on under **Settings > Cloud sync**. Recordings go straight from your phone to your own cloud, into a folder called Open Call Recorder. There is no server in between.

- **Google Drive** does not connect yet: the app’s registration with Google is not finished. It will need Google Play services. The app can see only the files it put there.
- **WebDAV** works with Nextcloud, ownCloud, Synology and others. The address must use https, and the password is stored encrypted on the phone.

Sync after each call, every few hours, at a set time on the days you pick, or only by hand. You also choose whether to wait for Wi-Fi or a charger, and which people, calls and lengths to copy. Notes and bookmarks stay on the phone, and deleting a recording never deletes its cloud copy.

A fork needs its own registration for Google Drive: enable the Drive API in a Google Cloud project, and add an Android OAuth client with the app’s package name and the SHA-1 of its signing key.

## Backup file

**Settings > Backup and restore** puts all recordings, names, notes, stars and bookmarks into one zip file, wherever you choose. Restoring adds what is missing and changes nothing that is already there. The file has no password, so keep it somewhere only you can open.

## Help by testing your phone

Open an issue with your phone's manufacturer, model and Android version, which microphone mode worked (Settings > Microphone mode), and how the other person sounded on the earpiece and on speaker.

Confirmed results go in [phones.json](app/src/main/assets/phones.json), so that the app starts with the right mode on that phone:

```json
[
  { "manufacturer": "Example", "model": "ABC-123", "source": "VOICE_RECOGNITION" }
]
```

Use the values of `ro.product.manufacturer` and `ro.product.model`. `source` is one of `VOICE_CALL`, `VOICE_RECOGNITION`, `MIC`, `VOICE_COMMUNICATION` or `CAMCORDER`.

## Build

You need JDK 17 or newer and the Android SDK (platform 36).

```
./gradlew testDebugUnitTest assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

### Release

Set `versionCode` and `versionName` in `app/build.gradle.kts`, update `.github/release-notes.md`, then push a tag such as `v0.1.0`. GitHub Actions builds, signs and publishes the APK.

## How it works

| File | Purpose |
|---|---|
| `CallService.kt` | Watches for calls, starts and stops recording |
| `CallTracker.kt` | Turns phone-state broadcasts into call start and end |
| `audio/CallRecorder.kt` | Reads the microphone, changes mode if Android mutes it, encodes AAC |
| `audio/VoiceBoost.kt` | Raises quiet voices |
| `audio/Adts.kt`, `audio/M4a.kt` | Record to a crash-safe format, then convert to .m4a |
| `VoiceService.kt` | Records by hand, and makes way for calls |
| `RecordWidget.kt`, `RecordTile.kt` | The buttons on the home screen and in the quick settings |
| `audio/Silence.kt` | Finds the gaps to skip |
| `data/Backup.kt` | Writes and reads backup files |
| `data/Store.kt` | Recordings database; recovers calls cut off by a crash |
| `data/PhoneFolder.kt` | Copies recordings to a folder other apps can open |
| `audio/Levels.kt` | Measures a recording for the zoomable wave |
| `sync/` | Cloud sync: when, what and where |
| `update/Updates.kt` | Checks GitHub for new versions |
| `ui/` | Screens |

## License

[GNU GPL 3.0](LICENSE). If you distribute a modified version, you must share its source under the same license. The fonts in the app and on the website, Unbounded and Onest, are under the SIL Open Font License. The voices in its sound demo were made with [Kokoro](https://huggingface.co/hexgrad/Kokoro-82M) (Apache 2.0).
