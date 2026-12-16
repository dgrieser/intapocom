# Intapocom

Audio intercom for Tapo C200 cameras on your local network. Android 8.0 or later. Connects directly over TCP port 8800, with no relay or go2rtc installation.

<img src="docs/intercom.png" width="280" alt="Push-to-talk controls"> <img src="docs/open-line.png" width="280" alt="Hands-free line controls">

[Phone APK](https://github.com/dgrieser/intapocom/releases/latest/download/intapocom-release.apk) · [Watch APK](https://github.com/dgrieser/intapocom/releases/latest/download/intapocom-wear-release.apk)

## Room shortcuts

On Android, long-press the home screen and add **Widgets → Intapocom room**. Pick a camera for each copy. Tap a widget to scroll to and highlight that camera. Reconfigure it from the launcher or remove it and add it again.

On Wear OS, add any of **Intapocom 1** through **Intapocom 4** from the tile picker. Tap **Choose room** to assign each tile separately. Tap a room to open its talk screen, then hold **Hold to talk** or tap **Open line** in hands-free mode. **Change room** lets you reassign the tile. The Intapocom watch-face complication opens the app in slots supporting monochrome icons.

Shortcuts show room names and never start audio by themselves. A removed room needs a new selection. Assignments are local to each device.

## Pixel Watch and Wear OS

<img src="docs/watch-menu.png" width="205" alt="Round watch camera list"> <img src="docs/watch-group.png" width="205" alt="Watch group selection"> <img src="docs/watch-call.png" width="205" alt="Watch push to talk">

Install `intapocom-release.apk` on your phone and `intapocom-wear-release.apk` on your watch. Use matching signed builds from 1.3 onward for settings transfer. The watch app uses Wear OS 3 or later and talks directly to cameras over Wi-Fi. Connect the watch to the camera network. The phone does not relay audio.

1. Open **Receive from phone** on the watch. Keep the screen open.
2. On the paired phone, tap the pencil, then **Watch**. Choose the watch if prompted and enter the eight-digit code shown on its screen. The code expires after two minutes or three incorrect attempts.
3. Review the camera list on the watch and choose **Restore** to replace its settings. This is a one-time copy. Repeat after changing phone settings. The app encrypts the settings before sending a transient [Wear OS message](https://developer.android.com/training/wearables/data/overview). Audio stays on the camera network.
4. Choose a room, or **Group talk** for multiple rooms. Hold the talk button, then release to keep listening. Tap the room name to return. Use **Mode** below the rooms for hands-free calls. **Stop all** ends audio. Scroll with the crown or a swipe.

For manual setup, choose **Add camera** and enter its name, address and Tapo password. This sideloading fallback uses a masked field on a protected screen. The Wear OS lint exception for direct password entry applies only to that setup method. Prefer phone transfer. If **Waiting for Wi-Fi** persists, open **Wi-Fi settings** below the room list.

For sideloading, enable wireless debugging on the watch, then use its pairing address and its separate debugging address with Android platform tools.

```sh
adb pair WATCH_IP:PAIR_PORT
adb connect WATCH_IP:DEBUG_PORT
adb -s WATCH_IP:DEBUG_PORT install -r intapocom-wear-release.apk
```

## Phone controls

1. Connect your phone to the same Wi-Fi as the cameras. Tap **Add camera** below the tiles (use the pencil first if you already have cameras), then **Scan for cameras**. Choose a camera by model and IP, confirm its address, name the tile and enter the Tapo account password. You can also enter a local IP or hostname manually.
2. Tap **Test & save**. The app checks the login directly with the camera before storing changes. An incorrect password or unreachable camera leaves the saved settings unchanged. When editing, leave the password blank to reuse the current one for the same address.
3. Allow microphone access for talk and notifications for background controls.
4. Choose **Push to talk** or **Open line**. The app remembers your choice.

<img src="docs/scan-list.png" width="246" alt="Discovery results with saved addresses marked"> <img src="docs/scan-filled.png" width="246" alt="Add camera with discovered IP and suggested name">

The phone searches the active local IPv4 network for about three seconds using TP-Link discovery broadcasts. Results appear as cameras reply. The scan sends no credentials and starts no audio. Saved IP addresses are marked. If a camera’s IP changes, edit its tile and scan again. Changing addresses requires entering the password again. Guest Wi-Fi and network isolation can block discovery. Use manual entry if broadcasts are blocked.

| Mode | Start | Stop |
| --- | --- | --- |
| Push to talk | Hold the lower part of a tile to listen and speak. | Release to stop the microphone and keep listening. Other listeners keep playing too. |
| Open line | Tap a camera to listen and speak hands-free. The screen stays awake. | Tap the same tile again to end both directions. Choosing another line closes the previous one. |

For multiple rooms, tap the broadcast icon beside the pencil. To start with one room selected, long-press anywhere on its tile in **Open line**. In **Push to talk**, long-press its glyph or the top of the tile. Holding the rest of the tile starts speech immediately.

Select individual tiles or **Select all**. A filled circle with the broadcast icon marks each selected room. Use **Hold to talk to group** or **Open group line** to speak. One microphone feeds independent camera connections. The footer shows how many are live. A busy room retries independently. Release the button or close the line before changing the selection.

Switching modes or leaving the intercom screen stops the microphone and closes any hands-free line. Background playback continues for other active listeners. **Stop all** on screen or in the notification ends all connections. Back or removing the task from Recents also ends them.

## Edit tiles

<img src="docs/edit.png" width="245" alt="Tile edit mode"> <img src="docs/style.png" width="226" alt="Color and display settings"> <img src="docs/group.png" width="245" alt="Group calling">

Tap the pencil to enter edit mode. Tap a tile to edit it or drag its dotted grip to change the order. Tapping the grip also lets you choose a position. **Tile style** offers 12 presets, a custom RGB picker, and searchable monochrome [Lucide](https://lucide.dev/) glyphs. Select **Both**, **Glyph** or **Title** for each tile. Tap **Apply**, then **Test & save**. Tap **Done** to return to the intercom.

### Volume meters

<img src="docs/meters.png" width="270" alt="Volume meter choices with previews">

Tap **Meter** under **Import**, **Export** and **Watch**. The button and picker preview the styles with simulated levels, without connecting to a camera. Choose **Dots** (default), **Bars** (shared baseline), **Line**, **Wave** (recent levels), **Segments**, **Split** (center outward) or **Hidden**. Both previous bar styles now use **Bars**. To copy a meter choice to your watch, update both apps and send the settings again.

## Encrypted backups

Use **Export** in edit mode. Choose a long, unique password, confirm it and choose a destination. The file includes camera addresses and login passwords, tile order and styles, meter and talk mode. The app cannot recover the backup password. Files use AES-256-GCM with a random 96-bit nonce and a PBKDF2-HMAC-SHA256 key derived with a random 128-bit salt and 600,000 iterations. Only ciphertext and the authenticated file header go to the file picker.

Use **Import** and unlock a trusted file to review its cameras. Confirm **Replace all** to stop audio and overwrite local settings. Import works offline. A wrong password, damaged file or cancellation leaves saved cameras unchanged.

## Audio status

Each tile shows the listening state or talk status. Its level meter shows incoming sound. The footer describes what the phone is sending. Both directions use separate connections and retry independently.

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

To run it, keep a private Java properties file outside the repository with ip and password entries. Pass its absolute path only for this command. Optionally set `INTAPOCOM_SECOND_HOST` to a second test camera with the same password for simultaneous silent talk tests.

```sh
INTAPOCOM_TEST_CAMERA=/absolute/path/to/.secret ./gradlew :app:testDebugUnitTest --tests dev.intapocom.LiveCameraTest --rerun-tasks
```

## Release signing

For local signing, copy `keystore.properties.example` to `keystore.properties` and fill in the fields, or use an existing properties file outside this checkout.

```sh
./gradlew assembleRelease -PkeystoreProperties=/absolute/path/to/keystore.properties
```

With a signing configuration, the signed files are `app/build/outputs/apk/release/app-release.apk` and `wear/build/outputs/apk/release/wear-release.apk`. Without signing properties Gradle produces unsigned files.

In GitHub Actions, run **Android APK** for a debug artifact. Select **Sign with the Android release key** or push a `v*` tag for a signed release artifact. Pull requests run the tests and lint with a debug APK. Pushing a `v*` tag also publishes both signed APKs to the corresponding GitHub Release. Tags with a hyphen are marked as prereleases. Manual builds stay in Actions. Set the following repository secrets before requesting a release. The workflow fails if a signing value is missing.

| Secret | Value |
| --- | --- |
| `SIGNINGKEY_BASE64` | Base64-encoded keystore |
| `KEY_ALIAS` | Signing key alias |
| `KEY_STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Private key password |

Use the same signing certificate for all updates to an installed build. Switching between debug and release keys requires uninstalling the previous build, which clears saved cameras.

## Credits

[Lucide Static](https://lucide.dev/guide/packages/lucide-static) 1.91.0 provides the offline icon font and name table. The [Lucide and Feather license notices](shared/assets/LUCIDE-LICENSE.txt) ship with the APK.
