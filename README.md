# Intapocom

Audio intercom for Tapo C200 cameras on your local network. Android 8.0 or later. Connects directly over TCP port 8800, with no relay or go2rtc installation.

<img src="docs/intercom.png" width="280" alt="Push-to-talk controls"> <img src="docs/open-line.png" width="280" alt="Hands-free line controls">

## Use

1. Connect your phone to the same network as the cameras. Tap **Add camera**, enter a name, local IP or hostname and the Tapo account password. The app uses the device’s admin login automatically.
2. Tap **Test & save**. The app checks the login directly with the camera before storing changes. An incorrect password or unreachable camera leaves the saved settings unchanged. When editing, leave the password blank to reuse the current one for the same address.
3. Allow microphone access for talk and notifications for background controls.
4. Choose **Push to talk** or **Open line**. The app remembers your choice.

| Mode | Start | Stop |
| --- | --- | --- |
| Push to talk | Hold a camera button to listen and speak. | Release to stop the microphone and keep listening. Other listeners keep playing too. |
| Open line | Tap a camera to listen and speak hands-free. The screen stays awake. | Tap **Close line** to end both directions. Choosing another line closes the previous one. |

Only one camera receives your voice at a time. Switching modes or leaving the intercom screen stops the microphone and closes any hands-free line. Background playback continues for other active listeners. **Stop all** on screen or in the notification ends all connections. Back or removing the task from Recents also ends them.

## Audio status

The status under a camera name and its level meter describe incoming sound. The footer describes what the phone is sending. Both directions use separate connections and retry independently.

- **Listening** means the app is receiving camera audio. Playback follows Android media volume and the current media output. If you see the meter move but hear nothing, check media volume and whether a Bluetooth headset is selected.
- **Waiting for camera audio** can appear briefly when the camera switches out of talk mode. If an audio timeout or refusal persists, close other camera viewers to free up a stream. An error number comes from the camera.
- **Mic live** means the phone is sending microphone frames. **Mic quiet** means no significant input for two seconds. If this persists while speaking, check Android microphone access. **Talk busy** means the camera declined the talk request. End other two-way calls to it.

Releasing push-to-talk turns off the microphone and discards queued speech. The last talk connection stays idle while the screen is active because closing it can interrupt camera audio. Switching cameras or modes, leaving the screen or pressing **Stop all** frees the talk channel for other clients. Listening retries network failures with delays from 250 ms to 5 seconds. When a camera sends a backlog, the app drops overflow to stay close to live audio.

## Echo and feedback

Both talk modes use Android's voice capture path when its acoustic echo canceller can be enabled. Otherwise the app falls back to the standard microphone. The phone keeps using the selected media output and volume.

A software filter also checks for echoes in both directions. It compares microphone input with recent playback from each active camera and checks returning camera audio against recently transmitted speech. It briefly reduces the level of matching audio and sustained loud feedback tones. It uses short buffers in memory and keeps both streams running.

Echo reduction depends on the room and speaker volume. Overlapping voices can briefly sound quieter. If a phone is close to a camera and feedback persists, lower media volume, move the phone away or use headphones.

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

The standard tests exercise audio packets, codecs and Android controls. The optional camera tests verify login, count incoming samples during and after silent transmissions, and force a talk connection drop to check hands-free recovery. They cannot verify audible speaker output or echo.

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
