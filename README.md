# UniRemote

**UniRemote** is a universal TV remote-control application for Android. It discovers compatible TVs on your local Wi-Fi network, allows you to pair with them, and turns your Android phone into a remote control.

The application provides power, navigation, volume, channel, media, touchpad, keyboard, and input-switching controls through a single interface.

UniRemote communicates directly with TVs over your local network. It does not require an account, use analytics, or depend on a third-party server.

## Supported TVs

| TV Brand | Implementation Status | Connection Method |
|---|---|---|
| Samsung (Tizen) | **Tested and working** | Secure WebSocket (port 8002), TV authorization prompt and saved pairing token |
| LG (webOS) | Implemented, not yet tested | webOS remote service (ports 3000 / 3001) |
| Roku / TCL (Roku-based TVs) | Implemented, not yet tested | Roku Remote API (port 8060) |
| Google TV / Android TV | Implemented, not yet tested | Android TV Remote Protocol v2 with a six-character pairing code |
| Hisense (VIDAA) | Implemented, not yet tested | MQTT over TLS (port 36669), pairing code on supported newer models |

**Compatibility note:** Google TV and Hisense use protocols that are not fully documented by their manufacturers. Their implementations are based on community documentation and may behave differently depending on the TV model and firmware version.

If you test one of these brands, please report your experience by opening a GitHub issue and including your TV model and the results.

### Not Supported

- Chromecast streaming devices.
- Non-smart TVs.
- Infrared-only televisions.
- Devices that do not expose a compatible network remote-control interface.

## Features

- Automatic TV discovery using SSDP and mDNS.
- Manual TV connection using an IP address.
- Support for multiple saved TVs.
- Room names for organizing saved devices.
- On-screen remote-control interface.
- Touchpad control mode.
- Keyboard control mode.
- Input switching between TV, HDMI 1 and HDMI 2.
- Connection status based on whether the TV has accepted the connection.
- Automatic reconnection.
- Recovery when a TV receives a new IP address.
- Optional haptic feedback.
- Optional button sounds.
- Secure storage of saved pairing information.

## Requirements

### Android Device

- Android 8.0 (API level 26) or newer.
- Wi-Fi connectivity.
- The phone and television must be connected to the same local Wi-Fi network.

### Development Environment

- Android Studio (current stable release).
- Android SDK 37.
- JDK version compatible with the project's Gradle configuration.
- Git for cloning and managing the repository.

## Build and Install

### 1. Clone the Repository

Open a terminal and run:

```bash
git clone https://github.com/DavisonMakuni/UniRemote.git
```

Navigate into the project directory:

```bash
cd UniRemote
```

### 2. Open the Project

1. Launch Android Studio.
2. Select **Open**.
3. Navigate to the cloned `UniRemote` folder.
4. Select the project folder.
5. Allow Gradle synchronization to complete.
6. Install any missing Android SDK components if prompted.

### 3. Connect an Android Device

1. Open your phone's Settings.
2. Navigate to **About Phone**.
3. Tap **Build Number** seven times to enable Developer Options, if necessary.
4. Open Developer Options.
5. Enable **USB Debugging**.
6. Connect your phone to your computer using a USB cable.
7. Approve the USB debugging authorization prompt on your phone.

### 4. Run the Application

1. Select your connected Android device in Android Studio.
2. Click **Run**.
3. Wait for the application to build and install.
4. Open UniRemote on your phone.

### Build an APK

You can also generate an APK without installing the application directly from Android Studio.

In Android Studio:

1. Open the **Build** menu.
2. Select **Build Bundle(s) / APK(s)**.
3. Select **Build APK(s)**.
4. Wait for the build to finish.
5. Open the generated APK location using the notification provided by Android Studio.

Alternatively, use the terminal:

**Windows PowerShell:**

```powershell
.\gradlew.bat assembleDebug
```

**Linux / macOS:**

```bash
./gradlew assembleDebug
```

The debug APK is normally generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Using the Application

### 1. Add a TV

1. Open UniRemote.
2. Navigate to **Devices**.
3. Select **Add Device**, or choose one of the available brand cards.
4. Wait for the application to scan the local network.
5. Select your television from the discovered devices.

You can also enter the TV's IP address manually.

### 2. Pair with Your TV

1. Select your TV.
2. Enter a room name.
3. Tap **Allow & Pair**.
4. Follow the pairing instructions displayed by your television.

Depending on the brand:

- **Samsung:** Approve the connection request on the TV.
- **LG:** Approve the connection request where prompted.
- **Google TV / Android TV:** Enter the six-character pairing code displayed by the television.
- **Hisense:** Enter the pairing code on supported newer models.
- **Roku:** Connect using the Roku remote-control interface.

### 3. Control Your TV

After a successful connection, the remote-control interface opens.

You can use the available controls for navigation, volume, channels, media playback, keyboard input, touchpad interaction and supported input switching.

The application attempts to reconnect automatically when a previously saved TV becomes available again.

### Local Network Permission

On Android 17 and newer, UniRemote requests local network access when required.

Select **Allow** so the application can discover and communicate with televisions on your Wi-Fi network.

## Important Behaviour and Status Information

UniRemote reports connection status based on whether the television has accepted the connection.

The TV does not necessarily report its current power state, volume, channel or selected input through the protocols used by this application.

Consequently, UniRemote displays connection status and the last input selected through the application rather than claiming to know the television's actual state.

## Project Architecture

The project follows a structured architecture that separates TV communication, data management, application state and the user interface.

```text
app/src/main/java/com/purpleblues/uniremote/
│
├── model/
│   └── TvBrand, TvDevice, TvKey, TvSource,
│       TvError and connection state
│
├── controller/
│   ├── TvRemoteController interface
│   ├── samsung/
│   ├── lg/
│   ├── roku/
│   ├── googletv/
│   └── hisense/
│
├── data/
│   ├── DeviceRepository
│   ├── TvDiscovery
│   ├── DiscoveryParsers
│   ├── IP address validation
│   └── Token encryption
│
├── viewmodel/
│   └── UniRemoteViewModel
│
└── ui/
    ├── Compose screens
    ├── Components
    ├── Theme
    └── Navigation

app/src/test/
└── Unit tests for IP validation,
    discovery parsing and TV protocols
```

### Technologies Used

- Kotlin
- Jetpack Compose
- Material 3
- Navigation Compose
- Kotlin Coroutines
- OkHttp
- Android SDK
- Gradle

Library versions are maintained in:

```text
gradle/libs.versions.toml
```

## Adding Another TV Brand

UniRemote uses a controller-based structure to support different television brands.

To add another brand:

1. Add an entry to `TvBrand`.
2. Create a new package under `controller/<brand>/`.
3. Implement the `TvRemoteController` interface.
4. Register the new controller in `controllerFor` inside `UniRemoteViewModel`.
5. Update `TvDiscovery` and `DiscoveryParsers` if the new brand requires additional discovery support.
6. If the TV uses a pairing code, expose it through `pairingCodeRequested` and `submitPairingCode`.
7. Add unit tests for the new protocol and its behaviour.

This structure helps keep brand-specific communication separate from the main application logic.

## Tests

UniRemote includes unit tests for important application components, including:

- IP address validation.
- TV discovery parsing.
- Google TV protocol handling.
- Hisense protocol handling.
- LG protocol handling.
- Roku protocol handling.
- Samsung protocol handling.
- Certificate pinning behaviour.

Run the unit tests from Android Studio or use the terminal.

**Windows PowerShell:**

```powershell
.\gradlew.bat testDebugUnitTest
```

**Linux / macOS:**

```bash
./gradlew testDebugUnitTest
```

Tests that require communication with physical televisions must be verified manually using compatible TV hardware.

## Privacy and Security

UniRemote is designed to communicate directly with televisions on the user's local network.

The application follows these security practices:

- Communication is restricted to supported TV protocols on the local network.
- No user account is required.
- No analytics or third-party application server is required.
- Saved TV information is stored privately on the phone.
- Pairing tokens are encrypted.
- TV certificates are pinned on first use.
- If a previously trusted TV presents a different certificate, the application refuses the connection.
- Network discovery uses a limited number of discovery packets and Android's service discovery rather than scanning every address on the network.

Users should only connect to televisions and networks they are authorized to access.

## Known Limitations

- Only one television can be controlled at a time.
- Google TV and Hisense do not yet support receiving typed text from the phone.
- Turning on a television from standby is limited and depends on the TV brand and model.
- Only IPv4 addresses are supported.
- Compatibility may vary between TV models and firmware versions.
- Some TV brands have implementations that have not yet been verified on physical hardware.

## Contributing

Contributions, bug reports and feature suggestions are welcome.

If you want to contribute:

1. Fork the repository.
2. Create a new branch for your changes.
3. Make your changes and add appropriate tests.
4. Commit your changes.
5. Push your branch to GitHub.
6. Open a pull request describing your contribution.

### Reporting Issues

When reporting a TV compatibility problem, include:

- TV brand and model.
- TV firmware version, if available.
- Phone model.
- Android version.
- The connection method used.
- The exact error message displayed.
- Steps to reproduce the problem.

Do not include passwords, private pairing tokens or other sensitive information in public issues.

## License

UniRemote is distributed under the **MIT License**.

See the [LICENSE](LICENSE) file for the complete license terms.

## Disclaimer

UniRemote is an independent project and is not affiliated with, sponsored by, or endorsed by Samsung, LG, Roku, Google, Hisense or TCL.

All product names, trademarks and registered trademarks belong to their respective owners.
