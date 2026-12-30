# Dude Park

An Android app that remembers where you parked. It:

- records your position every minute or two (and Google's guess of how you move) into a database on the phone;
- works out from that where you left the car or the bicycle, says so in a notification, and shows it as soon as you open the app;
- offers other possible places when it is wrong, and lets you point out the right one;
- shows the raw data on a map and on a timeline in developer mode;
- exports a time range as a file that someone else can view, and on Android 11+ keeps a backup copy you can restore.

> ⚠️ Recording costs battery: see [battery](docs/design/battery.md).

## Get the APK

1. Go to **Actions → Build debug APK → Run workflow** (on `main`).
2. When the run finishes, download the **dude-park-debug-apk** artifact from the run page and unzip it.
3. Install `app-debug.apk` on your phone (allow installs from unknown sources). Newer APKs install over the old one and
   keep your data (all builds share one signing key), so there is no need to uninstall first.

## More

- [Docs](docs/README.md): specs, design, decisions and how we work
- [TODO.md](TODO.md): open work
