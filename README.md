# Intapocom

Audio intercom for Tapo C200 cameras on your local network. Android 8.0 or later. Connects directly over TCP port 8800, with no relay or go2rtc installation.

<img src="docs/intercom.png" width="300" alt="Intercom with separate Hall and Desk talk buttons and one Stop all button">

## Use

1. Connect your phone to the same network as the cameras. Tap **Add camera**, enter a name, local IP or hostname and the Tapo account password. The app uses the device’s admin login automatically.
2. Allow microphone access for talk and notifications for background controls.
3. Hold **Hold to talk** on a camera. Listening and talk connect in parallel. **Talking…** indicates that microphone frames are being sent. Release to end transmission. The microphone also stops on cancellation, loss of focus or leaving the screen.
4. Press another camera to add it to the mix. All previously activated cameras keep playing. The phone’s media volume controls playback.
5. Press **Stop all** on screen or in the notification. Press any camera to start again. Home keeps playback running. Back or removing the task from Recents ends it.

Use the pencil to rename, update credentials or remove a camera. If talk is busy, end any other two-way call to that camera and press again. Listening retries network failures with delays from 250 ms to 5 seconds. Check the saved password after a login rejection.

## Media and privacy

The app requests no phone camera access, displays no images and saves no recordings. The tested C200 multiplexes video packets with audio even when asked to disable video. Intapocom requests the lower-bandwidth stream and discards non-audio packets without decoding images. Each active camera consumes bandwidth for that combined stream.

Inbound audio uses the camera's encrypted transport. Outbound G.711 A-law speech uses the Tapo talk protocol in cleartext. Use a trusted network. Credentials are stored locally with AES-GCM and Android Keystore. No credentials are bundled in the APK.

The protocol implementation draws on the [go2rtc Tapo client](https://github.com/AlexxIT/go2rtc/tree/master/pkg/tapo) and [MPEG transport implementation](https://github.com/AlexxIT/go2rtc/tree/master/pkg/mpegts). Firmware behavior may differ. The app supports PCMA at 8 kHz and PCMU at 16 kHz for listening and PCMA at 8 kHz for talk.

## Build and test

Use JDK 21, Android SDK platform 36, and Android build tools 35.0.0. Set ANDROID_HOME or configure the SDK in Android Studio.

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The standard tests exercise audio packets, codecs and Android controls. The optional camera test opens two successive listening sessions, each with two silent talk presses. It counts incoming samples during and after transmission. It cannot verify audible speaker output or echo.

To run it, keep a private Java properties file outside the repository with ip and password entries. Pass its absolute path only for this command.

```sh
INTAPOCOM_TEST_CAMERA=/absolute/path/to/.secret ./gradlew testDebugUnitTest --tests dev.intapocom.LiveCameraTest --rerun-tasks
```

## Release signing

For local signing, copy `keystore.properties.example` to `keystore.properties` and fill in the fields, or use an existing properties file outside this checkout.

```sh
./gradlew assembleRelease -PkeystoreProperties=/absolute/path/to/keystore.properties
```

With a signing configuration, the installable APK is `app/build/outputs/apk/release/app-release.apk`. Without it, Gradle produces an unsigned APK.

In GitHub Actions, run **Android APK** for a debug artifact. Select **Sign with the Android release key** or push a `v*` tag for a signed release artifact. Set the following repository secrets before requesting a release. The workflow fails if a signing value is missing.

| Secret | Value |
| --- | --- |
| `SIGNINGKEY_BASE64` | Base64-encoded keystore |
| `KEY_ALIAS` | Signing key alias |
| `KEY_STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Private key password |

Use the same signing certificate for all updates to an installed build. Switching between debug and release keys requires uninstalling the previous build, which clears saved cameras.
