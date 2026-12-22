# Dude Park

An Android app that will learn where you switch mode of transport, such as where you parked the car. So far it:

- records your position every minute (and Google's guess of how you move) into a database on the phone;
- shows it on a map and on a timeline, split into stops and moves and coloured by activity;
- lets you label what you really did and mark where you parked, and compares that with what it detected;
- exports a time range as a file that someone else can view, and on Android 11+ keeps a backup copy you can restore.

> ⚠️ Recording drains the battery: see [battery](docs/design/battery.md).

## Get the APK

1. Go to **Actions → Build debug APK → Run workflow** (on `main`).
2. When the run finishes, download the **dude-park-debug-apk** artifact from the run page and unzip it.
3. Install `app-debug.apk` on your phone (allow installs from unknown sources). Newer APKs install over the old one and
   keep your data (all builds share one signing key), so there is no need to uninstall first.

## More

- [Docs](docs/README.md): specs, design, decisions and how we work
- [TODO.md](TODO.md): open work
