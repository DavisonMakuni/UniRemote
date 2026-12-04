# UniRemote

A universal TV remote for Android. UniRemote finds TVs on your Wi-Fi, pairs with them, and turns your phone into a remote: power, arrow pad, volume, channels, media keys, touchpad, keyboard and input switching.

Everything stays on your home network. There is no account, no analytics and no server.

## Supported TVs

| Brand | Status | How it connects |
|---|---|---|
| Samsung (Tizen) | **Tested, works** | Secure WebSocket (port 8002), Allow popup on the TV, saved token |
| LG (webOS) | Implemented, **not yet tested** | webOS remote service (ports 3000 / 3001) |
| Roku / TCL (and Roku-based TVs) | Implemented, **not yet tested** | Roku remote API (port 8060) |
| Google TV / Android TV | Implemented, **not yet tested** | Android TV Remote protocol v2, 6-character pairing code |
| Hisense (VIDAA) | Implemented, **not yet tested** | MQTT over TLS (port 36669), code on newer models |

Google TV and Hisense use protocols that the manufacturers have not published, so they are built from community documentation and may behave differently between models. If you try one, please open an issue and tell me what happened.

Not supported: Chromecast sticks, non-smart TVs and infrared-only TVs.

## Features

- Automatic TV discovery (SSDP and mDNS), or add a TV by typing its IP address
- Several saved TVs, each with a room name
- On-screen remote, touchpad mode and keyboard mode
- Input switching: TV, HDMI 1, HDMI 2
- Honest status: Connected only appears when the TV has really accepted the connection
- Automatic reconnecting, and recovery when a TV gets a new IP address
- Optional haptic feedback and button sounds

## Requirements

- Android 8.0 (API 26) or newer
- Phone and TV on the same Wi-Fi network
- Android Studio (current stable) with Android SDK 37 to build it

## Build and install

1. Clone the repository and open the folder in Android Studio.
2. Let Gradle sync finish. Accept any prompt to install missing SDK components.
3. On your phone, turn on USB debugging (Settings > About phone > tap Build number 7 times, then Settings > Developer options > USB debugging).
4. Connect the phone, choose it in the device list and press **Run**.

To build an APK instead: Build > Build Bundle(s) / APK(s) > Build APK(s).

## Using the app

1. Open **Devices > Add Device**, or tap a brand card.
2. Tap your TV in the scan results (or add it by IP address), choose a room name, and tap **Allow & Pair**.
3. Follow the TV: choose **Allow** on Samsung or LG, or type the code shown by Google TV (or a newer Hisense) into the box that appears.
4. When pairing works, the remote opens. Next time the app connects by itself.

On Android 17 and newer, the app asks for local network access the first time. Choose **Allow**.

The TV never reports its power state, volume, channel or current input, so the app shows only connection status and the last input you chose.

## Project layout

```
app/src/main/java/com/purpleblues/uniremote/
  model/        TvBrand, TvDevice, TvKey, TvSource, TvError, connection state
  controller/   TvRemoteController interface + samsung/ lg/ roku/ googletv/ hisense/
  data/         DeviceRepository, TvDiscovery, DiscoveryParsers, IP validation, token encryption
  viewmodel/    UniRemoteViewModel (connection logic and the single UI state)
  ui/           Compose screens, components, theme, navigation
app/src/test/   Unit tests for parsing and the TV protocols
```

Built with Kotlin, Jetpack Compose (Material 3), Navigation Compose, coroutines and OkHttp. Library versions are in `gradle/libs.versions.toml`.

## Adding another brand

1. Add an entry to `TvBrand`.
2. Create `controller/<brand>/` with a class that implements `TvRemoteController`.
3. Return it from `controllerFor` in `UniRemoteViewModel`.
4. Teach `TvDiscovery` / `DiscoveryParsers` to find it.
5. If the TV shows a code, expose it through `pairingCodeRequested` and `submitPairingCode`; the code box appears on its own.
6. Add unit tests.

## Tests

Run the unit tests from Android Studio, or with `./gradlew testDebugUnitTest`. They cover IP validation, discovery parsing, and the message code for each brand. Anything that needs a real TV has to be checked by hand.

## Privacy and security

- The app talks only to TVs on your own network.
- Saved TVs, pairing tokens and certificate fingerprints are stored privately on the phone. Tokens are encrypted.
- TV certificates are pinned on first use. If a TV later shows a different certificate, the app refuses it.
- Scanning is gentle: a few discovery packets and Android's own service discovery, never an address sweep.

## Known limitations

- Only one TV is controlled at a time.
- Google TV and Hisense cannot receive typed text from the phone yet.
- Switching a TV on from standby is limited and depends on the brand.
- IPv4 only.

## Contributing

Issues and pull requests are welcome. When reporting a TV problem, include the TV brand and model, your phone model and Android version, and the exact message the app shows.

## License

MIT

## Disclaimer

UniRemote is an independent project and is not affiliated with or endorsed by Samsung, LG, Roku, Google, Hisense or TCL. All trademarks belong to their owners.
