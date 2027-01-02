# OpenCloak

OpenCloak is an Android VPN application built with Kotlin Compose, based on Cake-VPN and OpenVPN. It features an interactive map that allows users to select from various countries for their VPN connection.

## Features

- **Interactive map**: pick a country on the map. It fills with colour when you connect.
- **Automatic server list**: free public servers from [VPN Gate](https://www.vpngate.net), refreshed when the app opens and saved for offline starts. VPN Gate shows each caller only about 100 of its servers, so the app also reads eight public copies of its list on GitHub, each made from another place or time, and remembers servers for three days. It also lists the servers of [Riseup VPN](https://riseup.net/en/vpn), a free service run by a non-profit, and VPN Gate servers in China and India from [VPNHub](https://vpnhub.me). Turn any of the lists off in Settings, under Server lists. They are defined in [ServerFeed.kt](app/src/main/java/com/hotmail/shaundalco/opencloak/data/ServerFeed.kt).
- **Checked servers**: your phone asks every server to start an OpenVPN session, and only the ones that answer are listed. When you connect, the app moves on to the next server if one fails or has no internet.
- **Choose a server**: open a country to pick one of its servers by ping and speed, or let the app use the best one.
- **Your own servers**: import an `.ovpn` file from any provider.
- **Search and favourites**, dark and light themes, and a connection log.

VPN Gate servers are run by volunteers and keep connection logs. Don't rely on them for anything sensitive.

Runs on Android 8 (API 26) and later, and targets Android 17 (API 37). Built with Jetpack Compose and OpenVPN.

## Screenshots

<img src="docs/screenshots/home.webp" width="200" alt="Home screen, not connected"> <img src="docs/screenshots/connected.webp" width="200" alt="Home screen, connected to Japan"> <img src="docs/screenshots/light.webp" width="200" alt="Light theme, connected to Thailand"> <img src="docs/screenshots/servers.webp" width="200" alt="Server list">

## Installation

To just use the app, download the APK from the [latest release](https://github.com/shaun-dalco/OpenCloak/releases/latest) and open it on your phone. To build it yourself, follow the steps below.

### Prerequisites
- Android device or emulator (API 26+)
- Android Studio (latest version)
- OpenVPN configuration files (if required)

### Steps
1. Clone the repository:
   ```sh
   git clone https://github.com/shaun-dalco/opencloak.git
   cd opencloak
   ```
2. Open the project in Android Studio, or run `./gradlew :app:assembleDebug`.
3. Run the app on an emulator or a physical device.

### Building a release

Releases are signed with a private key that is not in this repository. Put the key's details in a properties file outside the repository, next to the keystore, with `storeFile` (the keystore's file name), `storePassword`, `keyAlias` and `keyPassword`. Then run:

```sh
./gradlew :app:assembleRelease -Popencloak.signing=/path/to/signing.properties
```

Without that option the release APK is built unsigned.

### Usage

    Open the app.
    Select a country from the map.
    Connect to the VPN.
    Enjoy secure and private browsing.

## License

This project is licensed under the Apache License 2.0 – see the LICENSE file for details. The OpenVPN engine in `vpnLib` comes from OpenVPN for Android and is under the GPL v2, see [vpnLib/LICENSE.txt](vpnLib/LICENSE.txt).

## Contributions

Contributions are welcome! Feel free to submit a pull request or report issues in the issue tracker.