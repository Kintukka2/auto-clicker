Cadence for Android: install from your Windows PC

Play Protect blocks installing Cadence from a browser or file manager
("App blocked to protect your device"), because Cadence uses Accessibility
to tap for you. Installing over USB debugging is not blocked.

1. On the phone, turn on USB debugging (one time):
   Settings > About phone > tap "Build number" 7 times,
   then Settings > System > Developer options > USB debugging.
2. Plug the phone into the PC with a USB data cable.
3. Double-click Install-Cadence.bat. Tap "Allow" on the phone when it asks.

The installer downloads Google's adb tool the first time (about 7 MB),
installs or updates Cadence, turns on its Accessibility service, and opens it.
To use Wi-Fi instead of a cable, run:  Install-Cadence.bat -Wireless
