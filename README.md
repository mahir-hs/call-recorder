# Open Call Recorder

A free call recorder for Android. It records your calls automatically and keeps them on your phone.

- No ads, account, subscription or tracking
- No internet permission, so the app cannot upload anything
- One app: no root, computer or helper app

**Status: early test version (0.1.0).** It needs testing on real phones. See [What to expect](#what-to-expect).

## Install

1. [Download `open-call-recorder.apk`](https://github.com/mahir-hs/call-recorder/releases/latest/download/open-call-recorder.apk) on your phone and open it (Android 8 or newer).
2. Open the app and follow the three setup steps: permissions, the accessibility switch, and battery saving.
3. Make a test call and listen to it.

If the accessibility switch is greyed out, tap it once, then open the app's **App info**, choose **⋮ > Allow restricted settings**, and try again. Android 13 and newer do this for apps installed outside an app store.

### Why does it need the accessibility switch?

Android silences the microphone for ordinary apps during a call, but not for accessibility services. The app uses the switch only for that. It subscribes to no accessibility events and cannot read the screen: see [call_service.xml](app/src/main/res/xml/call_service.xml).

## What to expect

Since Android 10, only apps built into the phone can record the call itself. Every other app, including this one, records through the microphone.

| Call is on | You | The other person |
|---|---|---|
| Speaker | Clear | Usually clear |
| Earpiece | Clear | Depends on the phone: clear, quiet or missing |
| Earphones or Bluetooth | Usually clear | Often missing |

After a call, the app asks whether you can hear both voices. If you answer **No**, the next call uses another microphone mode, until one works or all have been tried. Android often mutes every mode except Voice recognition during a call; the app detects that, switches back, and does not try the muted mode again.

It records normal SIM calls. It does not record WhatsApp or other internet calls.

Recordings are in the app's private storage, so **uninstalling the app deletes them**. Use **Save a copy** for any you want to keep.

In some places you must tell the other person that you are recording. Check the rules where you live.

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
| `data/Store.kt` | Recordings database; recovers calls cut off by a crash |
| `ui/` | Screens |

## License

[GNU GPL 3.0](LICENSE). If you distribute a modified version, you must share its source under the same license.
