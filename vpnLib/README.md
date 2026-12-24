# vpnLib

The OpenVPN engine, taken from [OpenVPN for Android](https://github.com/schwabe/ics-openvpn)
(`ics-openvpn`) 0.7.69, commit `69f3336676a7`. It is licensed under the GPL v2 with extra
terms, see [LICENSE.txt](LICENSE.txt).

## What was changed

- Left out: the OpenVPN 3 core, the screens of the original app, its remote control
  API for other apps, managed configurations and start on boot.
- Changes to upstream files are marked with an `OpenCloak:` comment.
- Added: `OpenVpnApi` (start and stop) and `NotificationChannels`.
- The service runs in the app's own process, so the app can use `VpnStatus` directly.

## Updating

1. Change `ICS_OPENVPN_COMMIT` and `NDK_VERSION` in `native/build-native.sh` and run it.
   It rebuilds the programs in `src/main/jniLibs` and `src/main/assets` and checks that
   the 64-bit ones support 16 KB memory pages.
2. Copy the Java sources from the same commit and apply the changes above again.
