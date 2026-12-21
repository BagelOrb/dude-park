# Location

## POC: continuous logging
The [POC spec](../specs/poc-location-log.md) records a fix every 60 s with the
fused location provider (`PRIORITY_HIGH_ACCURACY`) from a foreground service
of type `location`, started while the app is visible, so no
background-location permission is needed. Every fix is stored unfiltered.
**This drains the battery: see [battery](battery.md), a must-fix.**

### As built (T2)
- `FusedLocationSource.fixes(intervalMillis)`: `callbackFlow` around
  `FusedLocationProviderClient.requestLocationUpdates` with
  `PRIORITY_HIGH_ACCURACY`, interval and minimum interval 60 s; `awaitClose`
  removes the updates. Missing or revoked fine location fails the flow with a
  `SecurityException`.
- `LocationRecorder.run()` collects it and saves every fix unchanged to the
  Room location log. `TrackingService` (foreground service, type `location`,
  `START_NOT_STICKY`) hosts the recorder, shows an ongoing low-importance
  notification with a **Stop** action, and stops itself if the recorder fails.
  It is started from the visible home screen, so no background-location
  permission is needed.
- **Failure handling:** every way tracking can end by itself is reported as a
  `TrackingFailure` in `TrackingState` and shown on the home screen.
  `FusedLocationSource` closes its flow with the error when the
  `requestLocationUpdates` task fails (e.g. no Play Services);
  `LocationRecorder.run()` turns a `SecurityException` into `PermissionRevoked`
  and any other error into `LocationUnavailable`, and returns normally.
  `TrackingService` reports `PermissionRevoked` itself when `startForeground`
  is refused (Android 14+ throws if location was revoked just before the start)
  and stops. `ACTION_STOP` on a fresh service enters the foreground first, so
  it can't trip the "did not call startForeground" crash.
- `allowBackup="false"`: the location log is not uploaded to cloud backup
  or copied by device transfer.
- Permissions: Start needs precise location (fine + coarse asked together);
  `POST_NOTIFICATIONS` is asked on Android 13+ but optional.
- Fused fixes carry the provider name `fused` (or whatever the fused provider
  reports); the GPS check keeps using the raw `gps` provider.

The sections below describe the original one-screen GPS check, which T1 of
the spec keeps working on the new architecture (now a second screen).

## Provider
We use the framework `LocationManager` with the `gps` provider, not Google
Play Services' `FusedLocationProviderClient`.

- The goal is to prove that the **GPS** works, so we ask the GPS chip directly
  rather than a fused mix of Wi-Fi, cell and GPS.
- It needs no Google Play Services, so it also works on de-Googled phones and
  emulators without Play.

Trade-off: a first fix can take tens of seconds, and it usually doesn't come
indoors.

**Planned for the full app:** continuous tracking uses the fused location
provider together with Activity Recognition (below). Direct GPS reads stay
available as a debug mode. See [technology](technology.md).

## Getting a fix
- Android 11+ (API 30): `LocationManager.getCurrentLocation(GPS_PROVIDER, …)`.
- Older versions: `requestSingleUpdate(GPS_PROVIDER, …)`.
- On launch the screen first shows the last known GPS fix (if any), then
  requests a fresh one. **Refresh** requests a fresh one again.

## Permissions
- Manifest: `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION` (Android 12+
  requires asking for both together).
- Asked at runtime on launch and when **Refresh** is tapped without permission.
- If the user grants only approximate location, we say that GPS needs
  precise location.
- No background location: we only read location while the screen is open.

## Activity estimates (built in T5)
While tracking, `LocationRecorder` switches `ActivityUpdates` on (and off in
its `finally`). `GoogleActivityUpdates` calls
`ActivityRecognitionClient.requestActivityUpdates(60_000, pendingIntent)`; the
`PendingIntent` is a mutable broadcast (`FLAG_MUTABLE`, so Play Services can add
the result on Android 12+) to the non-exported `ActivityEstimateReceiver`. The
receiver turns each `ActivityRecognitionResult` into an
[activity estimate](../glossary.md) (`toActivityEstimate`) and saves it with
`goAsync()` in a coroutine. The estimate that belongs to a fix is the latest one
at or before the fix, at most 2 minutes earlier (`estimateFor`).
`ACTIVITY_RECOGNITION` is asked on Start (Android 10+) together with the
location permissions; without it tracking still runs, `start()` only logs the
refusal, and the home screen says activity isn't recorded. Only these
estimates are built so far; the transition API below is still planned.

## Activity Recognition transitions (planned)
Google Play Services' Activity Recognition Transition API reports when the user
starts or stops an activity: `IN_VEHICLE`, `ON_BICYCLE`, `WALKING`, `RUNNING`,
`STILL` (each with an ENTER and EXIT event).

- **How it works:** it reads short bursts of motion-sensor data, mainly the
  accelerometer, and classifies them with on-device machine-learning models. On many
  phones this runs on a low-power sensor hub. Google doesn't document which
  other signals it uses.
- **Cost:** very low battery use, and it works without a GPS fix.
- **Latency:** a transition can be reported tens of seconds to a few minutes
  after it happens. So the app should look *back* in its location database
  for the actual spot (for example, where the speed dropped to walking pace)
  rather than use the position at the time of the event.
- **Permission:** `ACTIVITY_RECOGNITION` is a runtime permission on Android 10+.
- **Use in this app:** an `IN_VEHICLE` exit or a `WALKING` enter is a candidate
  mode-of-transport change; the filters then confirm it against the GPS track.
