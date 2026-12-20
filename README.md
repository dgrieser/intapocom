# Intapocom

Audio intercom for Tapo C200 cameras on your local network. Android 8.0 or later. Connects directly over TCP port 8800, with no relay or go2rtc installation.

<img src="docs/intercom.png" width="280" alt="Push-to-talk controls"> <img src="docs/open-line.png" width="280" alt="Hands-free line controls">

[Phone APK](https://github.com/dgrieser/intapocom/releases/latest/download/intapocom-release.apk) · [Watch APK](https://github.com/dgrieser/intapocom/releases/latest/download/intapocom-wear-release.apk)

## Room shortcuts

On Android, long-press the home screen and add **Widgets → Intapocom room**. Pick a camera or saved group for each copy. Tap a widget to scroll to and highlight its tile. Reconfigure it from the launcher or remove it and add it again.

On Wear OS, add any of **Intapocom 1** through **Intapocom 4** from the tile picker. Each tile shows up to seven round bubbles for cameras and saved groups. Tap one to open its talk screen. The Intapocom watch-face complication opens the app in slots supporting monochrome icons.

In the watch app, scroll down to **Watch tiles** and pick a tile number. Tap **Clear selection** below the list, then select cameras and groups in the order you want. The numbers show the bubble positions. Tap an item again to remove it. Scroll back up and tap **Save**.

Each tile keeps its own selection and order. **Automatic** follows the watch home screen, seven bubbles per tile. A tile with no further rooms repeats the first set. If you pinned a room in an earlier version, it appears first until you reconfigure the tile.

Shortcuts never start audio by themselves. Widget and tile assignments stay on each device.

## Saved groups

<img src="docs/groups.png" width="225" alt="Downstairs and All rooms group tiles mixed with phone cameras"> <img src="docs/group.png" width="225" alt="Two selected cameras and the Save group button"> <img src="docs/watch-group.png" width="190" alt="Save a group on the watch">

Group tiles have a **stacked layers badge** on the phone and a **dotted inner ring** on the watch, including Wear OS tiles. Both markers stay visible when you change the glyph or hide the title.

- **Phone** — Tap the broadcast icon beside the pencil, select at least two cameras, then tap **Save group** and name it. Hold the lower part of the group tile to talk, or tap it in **Open line** mode. To change the group, tap the pencil, then its tile. You can rename it, change its members, choose **Tile style** or delete it.
- **Watch** — Open **Group talk**, select at least two cameras and tap **Save group** below the list. Enter a name and tap **Save**. Tap the group's bubble in the app or on a Wear OS tile, then hold the microphone or tap the handset. Long-press the bubble in the app to change members, then tap **Edit group** to rename, restyle or delete it.

You can still talk to a temporary selection without saving it. Renaming or reordering cameras keeps groups intact. Removing a camera removes it from its groups. Groups with fewer than two cameras disappear.

## Pixel Watch and Wear OS

<img src="docs/watch-menu.png" width="190" alt="A group and six cameras in a honeycomb"> <img src="docs/watch-tile.png" width="190" alt="Wear OS tile with a Home group and four cameras"> <img src="docs/watch-call.png" width="190" alt="Round push-to-talk microphone"> <img src="docs/watch-line.png" width="190" alt="Hands-free phone button">

The watch app runs on Wear OS 3 or later. You can [install it from your Android phone](#install-from-your-android-phone) or [use a computer](#install-with-adb). For settings transfer, use matching signed phone and watch builds from version 1.3 onward.

### Install from your Android phone

These steps use [Wear Installer 2](https://play.google.com/store/apps/details?id=org.freepoc.wearinstaller2) on the phone and a Pixel Watch running Wear OS 4 or later. German watch menu names appear in parentheses.

1. **Download both APKs on your phone.** Open the [phone APK](https://github.com/dgrieser/intapocom/releases/latest/download/intapocom-release.apk) and tap **Install**. If prompted, allow your browser or file manager to install unknown apps, then revoke that permission after installation. Leave the [watch APK](https://github.com/dgrieser/intapocom/releases/latest/download/intapocom-wear-release.apk) in **Downloads**. Install Wear Installer 2 from Google Play on the phone only.
2. **Connect over Wi-Fi.** Use the same trusted Wi-Fi network on both devices, or turn on your phone's hotspot and join it from the watch under **Settings → Connectivity → Wi-Fi** (**Einstellungen → Konnektivität → WLAN**). Bluetooth pairing alone is insufficient.
3. **Unlock developer options on the watch.** Go to **Settings → System → About → Versions** (**Einstellungen → System → Info → Versionen**) and tap **Build number** (**Build-Nummer**) seven times.
4. **Enable debugging.** Return to the main **Settings** list. Near the bottom, open **Developer options** (**Entwickleroptionen**). Enable **ADB debugging** (**ADB-Debugging**) and **Wireless debugging** (**Debugging über WLAN**). Tap **Allow** (**Zulassen**) for this network. You can leave **Always allow** unchecked.
5. **Enter the watch IP first.** Open **Wireless debugging** on the watch. Under **IP address and port** (**IP-Adresse und Port**), an address might read `192.168.1.42:37891`. Enter just `192.168.1.42` in the IP field on Wear Installer 2's home screen and tap **Done**. Use your watch's actual numbers throughout.
6. **Pair once.** In Wear Installer 2, open the menu and tap **Pair with watch → Enable**. On the watch, tap **Pair new device** (**Neues Gerät koppeln**) and keep the screen awake. In the phone dialog, type the six-digit code, one space and the five-digit **pairing port**, for example `123456 41235`. The port follows the colon even if the watch shows a `.local` hostname or wraps the digits onto another line. Tap **Done**. Wait for Wear Installer 2 to appear under **Paired devices** (**Gekoppelte Geräte**) on the watch.
7. **Set the connection port.** Go back one screen to **Wireless debugging**. Read the current port under **IP address and port**. Enter that number in the port field beside the IP on Wear Installer 2's home screen (`37891` in the example). **The pairing port only works in step 6.**
8. **Install the watch APK.** In Wear Installer 2, tap **Custom APK**, select **Downloads → intapocom-wear-release.apk**, then tap **Continue** and **Install**. Approve the connection on the watch if prompted. Wait for success and open **Intapocom** from the watch's app list.
9. **Turn off Wireless debugging and ADB debugging** on the watch. If you used a hotspot, switch back to the cameras' Wi-Fi before [setting up rooms](#copy-rooms-to-the-watch).

**Updates and troubleshooting.** If Wear Installer 2 is already listed under **Paired devices**, skip step 6. For **Could not connect to watch**, tap **Restart** in Wear Installer 2 and recheck both the IP and the connection port. They can change when Wi-Fi or debugging reconnects. If pairing expired, reopen **Pair new device** for a fresh code and pairing port. See the [Wear Installer 2 guide](https://freepoc.org/wear-installer-2-help-page/) for more help.

### Install with ADB

On a computer with [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools), download the watch APK and open a terminal in its folder. Join the same Wi-Fi as the watch and follow steps 3–4 above. On the watch, open **Wireless debugging → Pair new device**. Replace the placeholders below with the watch IP and ports. Enter the pairing code when prompted, then return to **Wireless debugging** for the separate connection port (`DEBUG_PORT`).

```sh
adb pair WATCH_IP:PAIR_PORT
adb connect WATCH_IP:DEBUG_PORT
adb -s WATCH_IP:DEBUG_PORT install -r intapocom-wear-release.apk
```

Turn off wireless and ADB debugging when finished.

### Copy rooms to the watch

First [add cameras on the phone](#phone-controls). Keep the paired phone and watch nearby with Bluetooth on for the transfer. Connect the watch to the cameras' Wi-Fi for audio. It talks to them directly.

1. Open **Receive from phone** on the watch. Keep the screen open.
2. On the phone, tap the pencil, then **Watch**. Choose the watch if prompted. Enter the **eight-digit Intapocom code** from the watch and tap **Send**. This code expires after two minutes or three incorrect attempts.
3. Review the camera list on the watch and tap **Restore** to stop audio and replace the watch's settings. Wait for **Backup restored**. Allow microphone access for talking and notifications for background controls when prompted.

This is a one-time copy. Update both apps to transfer saved groups. **Restore** replaces any groups you created on the watch with the phone's groups. The app encrypts the settings, including camera passwords, before sending a transient [Wear OS message](https://developer.android.com/training/wearables/data/overview). Audio stays on the camera network.

### Watch controls

Tap a camera or group bubble to open its talk screen. Scroll with the crown or swipe to find more bubbles, **Group talk** and **Mode**.

- **Push to talk** — Hold the microphone until it turns coral. Release to keep listening. On a single camera screen, a brief delay lets you start a swipe on the microphone.
- **Open line** — Tap the handset to talk hands-free. Tap the crossed-out handset to close the line.
- **Switch modes** — On a camera screen, swipe left or right to toggle between push-to-talk and open line. The watch remembers the mode. Switching closes an open line and keeps the same room selected with the microphone off.
- **Switch rooms** — Swipe up for the next camera or group in the watch grid, or down for the previous one. The list wraps at either end. Switching closes an open line and leaves the new microphone off. Existing push-to-talk listeners keep playing.
- **Return or stop** — Tap the room name to return to the bubbles. Tap the stop icon below the meter to end all audio.

For manual setup, choose **Add camera** and enter its name, address and Tapo password. This sideloading fallback uses a masked field on a protected screen. The Wear OS lint exception for direct password entry applies only to that setup method. Prefer phone transfer. If **Waiting for Wi-Fi** persists, open **Wi-Fi settings** below the room list.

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

<img src="docs/edit.png" width="245" alt="Tile edit mode"> <img src="docs/style.png" width="226" alt="Color, size and display settings"> <img src="docs/watch-style.png" width="190" alt="Watch group style preview">

**Phone** — Tap the pencil. Drag a tile by its dotted grip, or tap the grip to choose any grid position. Tap the tile itself to edit it. Under **Tile style**, choose a preset or custom RGB color and search the [Lucide](https://lucide.dev/) glyphs. Tap **Apply**, then **Save** for a group or **Test & save** for a camera.

**Watch** — Scroll to **Edit tiles** and select a camera or group. Choose **Move** to pick its position, or **Tile style** to change its appearance on the watch and all its Wear OS tiles. Choose a color preset or enter a six-digit hex color. Tap **Choose glyph** to browse or search. Tap **Apply** to save.

Both apps let you show **Both**, **Glyph** or **Title** and choose **Small**, **Medium**, **Large** or **XL**. Existing Standard tiles appear as Medium. Size changes tile height on the phone and relative bubble diameter on the watch. With six or seven bubbles, move your favorite to position **4** to put it in the center. Swipe vertically or turn the crown to scroll. Bubbles shrink near the edge of the screen and keep their full touch area. [Copy settings to the watch](#copy-rooms-to-the-watch) to replace its grid with the phone's order and styles.

### Volume meters

<img src="docs/meters.png" width="270" alt="Volume meter choices with previews">

Tap **Meter** under **Import**, **Export** and **Watch**. The button and picker preview the styles with simulated levels, without connecting to a camera. Choose **Dots** (default), **Bars** (shared baseline), **Line**, **Wave** (recent levels), **Segments**, **Split** (center outward) or **Hidden**. Both previous bar styles now use **Bars**. To copy a meter choice to your watch, update both apps and send the settings again.

## Encrypted backups

Use **Export** in edit mode. Choose a long, unique password, confirm it and choose a destination. The file includes camera addresses and login passwords, saved groups, tile order and styles, meter and talk mode. The app cannot recover the backup password. Files use AES-256-GCM with a random 96-bit nonce and a PBKDF2-HMAC-SHA256 key derived with a random 128-bit salt and 600,000 iterations. Only ciphertext and the authenticated file header go to the file picker.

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
