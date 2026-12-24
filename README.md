# OpenCloak

OpenCloak is an Android VPN application built with Kotlin Compose, based on Cake-VPN and OpenVPN. It features an interactive map that allows users to select from various countries for their VPN connection.

## Features

- 📍 **Interactive Map** – Choose your VPN location by selecting a country on the map.
- 🔒 **Secure VPN Connection** – Powered by OpenVPN for reliable and encrypted connections.
- 📱 **Modern UI with Jetpack Compose** – Built using Kotlin Compose for a smooth user experience.
- 🚀 **API Level Support** – Targets Android 17, API level 37 (minimum API level 26).

## Screenshots

*Coming soon!*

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