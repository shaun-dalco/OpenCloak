# OpenCloak

OpenCloak is an Android VPN application built with Kotlin Compose, based on Cake-VPN and OpenVPN. It features an interactive map that allows users to select from various countries for their VPN connection.

## Features

- **Interactive map**: pick a country on the map. The map lights up around it when you connect.
- **Automatic server list**: free public servers from [VPN Gate](https://www.vpngate.net), refreshed when the app opens and saved for offline starts. If one server doesn't answer, the app tries the next one in that country.
- **Your own servers**: import an `.ovpn` file from any provider.
- **Search and favourites**, dark and light themes, and a connection log.

VPN Gate servers are run by volunteers and keep connection logs. Don't rely on them for anything sensitive.

Runs on Android 8 (API 26) and later, and targets Android 17 (API 37). Built with Jetpack Compose and OpenVPN.

## Screenshots

<img src="docs/screenshots/home.webp" width="240" alt="Home screen, not connected"> <img src="docs/screenshots/connected.webp" width="240" alt="Home screen, connected to Japan"> <img src="docs/screenshots/servers.webp" width="240" alt="Server list">

## Installation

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

### Usage

    Open the app.
    Select a country from the map.
    Connect to the VPN.
    Enjoy secure and private browsing.

## License

This project is licensed under the Apache License 2.0 – see the LICENSE file for details. The OpenVPN engine in `vpnLib` comes from OpenVPN for Android and is under the GPL v2, see [vpnLib/LICENSE.txt](vpnLib/LICENSE.txt).

## Contributions

Contributions are welcome! Feel free to submit a pull request or report issues in the issue tracker.