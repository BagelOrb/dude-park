# Dude Park

An Android app that will learn where you switch mode of transport, such as where
you parked the car. Right now it's a proof of concept that shows your
current GPS position; logging positions and showing them on a map is being
built ([spec](docs/specs/poc-location-log.md)).

> ⚠️ The current version drains the battery: see [battery](docs/design/battery.md).

## Get the APK

1. Go to **Actions → Build debug APK → Run workflow** (on `main`).
2. When the run finishes, download the **dude-park-debug-apk** artifact from
   the run page and unzip it.
3. Install `app-debug.apk` on your phone (allow installs from unknown sources).

## More

- [Docs](docs/README.md): specs, design, decisions and how we work
- [TODO.md](TODO.md): open work
