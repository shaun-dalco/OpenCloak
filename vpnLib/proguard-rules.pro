# Applied to the app when it is built with minification.
# Profiles are saved with Java serialization, and native code calls into core.
-keep class de.blinkt.openvpn.VpnProfile { *; }
-keep class de.blinkt.openvpn.core.** { *; }
