# Location

## POC: continuous logging
The [POC spec](../specs/poc-location-log.md) records a loc every 60 s, or [less often](#sampling) where nothing is expected to change, with the
fused location provider from a foreground service
of type `location`, started while the app is visible, so starting needs no
background-location permission (it helps resuming, see [below](#keeps-running)). Every loc is stored unfiltered.
GPS rests while the user [is still](#still).
What this costs: [battery](battery.md).

### As built
- `FusedLocationSource.locs(poll)`: `callbackFlow` around
  `FusedLocationProviderClient.requestLocationUpdates`, with the interval and priority of the `Poll`; `awaitClose`
  removes the updates. Missing or revoked fine location fails the flow with a
  `SecurityException`.
- `LocationRecorder.run()` collects it and saves every loc unchanged to the
  Room location log. `TrackingService` (foreground service, type `location`,
  `START_STICKY`) hosts the recorder, shows an ongoing low-importance
  notification with a **Stop** action, and stops itself if the recorder fails.
  *Stop*, also from the app, is a command to the service: the notification goes at once, but the service ends only when the
  recorder has finished (last locs, park pins, backup copy). A *Start* meanwhile keeps the service and
  waits for the last locs of the stopped recording, so the log stays in order.
  It is started from the visible tracking screen or its banner on Home.
- <a id="keeps-running"></a>**Keeps running** ([spec](../specs/keep-tracking.md)):
  switching apps or swiping the app from the recents leaves the service alone.
  If Android ends the process, it recreates the sticky service with a null
  intent, and tracking resumes. If the app was swiped from the recents around
  that moment, the recreated service may get only `onTaskRemoved`, which
  resumes too. The app isn't visible then, so Android can refuse location;
  `ACCESS_BACKGROUND_LOCATION` ("Allow all the time") makes that less likely. It
  is optional: the tracking screen hints at it. A refused service is reported as
  `TrackingFailure.NotResumed` with a notification; Android 10–13 may instead
  let it run but deliver no locs, which makes it [blind](#blind).
- <a id="restart"></a>**After a reboot or an app update** `RestartReceiver` hears `BOOT_COMPLETED` or `MY_PACKAGE_REPLACED`, and `TrackingResumer` starts the
  service if `TrackingSwitch` is on and `tracking.resumeAfterRestart` allows it. The switch is what the user wants, in private
  SharedPreferences ([why there](../specs/keep-tracking.md#restart)); `TrackingState` is what happens. It never records twice: there is one service, and a resume
  that finds a recording leaves it alone, whether that came from *Start*, from Android or from the restart after damage.
  - What Android allows ([start from the background](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start),
    [Android 15](https://developer.android.com/about/versions/15/behavior-changes-15#fgs-boot-completed)): both broadcasts may
    start a foreground service, and type `location` isn't among those barred after a boot. But without "Allow all the
    time" Android 14+ throws a `SecurityException`, and Android 11–13 start a service that gets no locs. The service reports
    `NotResumed` at once in both cases.
  - The tap on that notification goes to the service: one started by a tap on a notification may use location without "Allow all the time".
  - `BOOT_COMPLETED` comes after the first unlock, so nothing is recorded between a reboot at night and that.
- <a id="restricted"></a>**Restricted in the background:** the user, or the phone's battery saving, can set the app to *Restricted*. Then Android
  [takes a foreground service out of the foreground](https://developer.android.com/topic/performance/background-optimization) once the
  app isn't on the screen, and holds back `BOOT_COMPLETED`, so tracking neither lasts nor resumes. `LocationPrerequisites.backgroundRestricted()`
  reads it (`ActivityManager.isBackgroundRestricted`, Android 9+); the tracking screen hints at it, and About shows it. The app can't lift it,
  and Android has no documented screen for the battery use of one app, so the button opens the app's settings, which lead there.
  - Not read: whether battery optimisation is on, as it is for nearly every app and doesn't end tracking; and the standby bucket, which
    is about jobs and alarms.
  - Not known: whether Samsung's lists of sleeping apps are reported this way too.
- **Notification** (`TrackingNotifications`): Android 13+ lets the user swipe it
  away; its delete intent makes the service post it again, but never starts
  tracking (the swipe may arrive after *Stop*).
- **Failure handling:** every way tracking can end by itself is reported as a
  `TrackingFailure` in `TrackingState` and shown on the tracking screen.
  `FusedLocationSource` closes its flow with the error when the
  `requestLocationUpdates` task fails (e.g. no Play Services);
  `LocationRecorder.run()` returns normally with one of these reasons, and `TrackingService` gives the reason when it is refused itself.
  Each has its own text (`failureText`):

  | Reason | When |
  |--------|------|
  | `PermissionRevoked` | The source throws a `SecurityException`, or `startForeground` is refused and precise location isn't allowed |
  | `StorageFailed` | Saving a loc fails, or another query of the recording does. A closed database cancels its queries, so a cancellation that nobody asked for counts too |
  | `LocationUnavailable` | Any other error |
  | `StartRefused` | Android refuses the service on *Start*, although precise location is allowed |
  | `NotResumed` | The same, on a resume or a tap on the notification about one |

  *Start* takes the message away at once (`TrackingState.dismissFailure`), before the permission prompt. A failed recording can still be
  finishing its pins and backup then, so the service goes by `TrackingState.lastFailure`, which stays until a new recording starts.
  A refused service stops, with the recording if there is one. A recording that fails gives a notification, unless the user had stopped it. `ACTION_STOP` on a fresh service enters the foreground first, so
  it can't trip the "did not call startForeground" crash.
- `allowBackup="false"`: the location log is not uploaded to cloud backup
  or copied by device transfer.
- Permissions: Start needs precise location (fine + coarse asked together);
  `POST_NOTIFICATIONS` is asked on Android 13+ but optional.
- Fused locs carry the provider name `fused` (or whatever the fused provider
  reports); the GPS check keeps using the raw `gps` provider.

The next three sections are about the GPS check screen, opened from Status. *Add vehicle* and the
[my-location button](ui.md#home-homescreen--homeviewmodel) read the same one-shot GPS.

## Provider
We use the framework `LocationManager` with the `gps` provider, not Google
Play Services' `FusedLocationProviderClient`.

- The goal is to prove that the **GPS** works, so we ask the GPS chip directly
  rather than a fused mix of Wi-Fi, cell and GPS.
- It needs no Google Play Services, so it also works on de-Googled phones and
  emulators without Play.

Trade-off: a first loc can take tens of seconds, and it usually doesn't come
indoors.

Tracking uses the fused provider instead (above), with [activity estimates](#activity-estimates) beside it.

## Getting a loc
- Android 11+ (API 30): `LocationManager.getCurrentLocation(GPS_PROVIDER, …)`.
- Older versions: `requestSingleUpdate(GPS_PROVIDER, …)`.
- On launch the screen first shows the last known GPS loc (if any), then
  requests a fresh one. **Refresh** requests a fresh one again.

## Permissions
- Manifest: `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION` (Android 12+
  requires asking for both together).
- Asked at runtime on launch and when **Refresh** is tapped without permission.
- If the user grants only approximate location, we say that GPS needs
  precise location.
- The GPS check needs no background location: it only reads location while the screen is open.

## Activity estimates
While tracking, `LocationRecorder` switches `ActivityUpdates` on (and off in
its `finally`). `GoogleActivityUpdates` calls
`ActivityRecognitionClient.requestActivityUpdates(60_000, pendingIntent)`; the
`PendingIntent` is a mutable broadcast (`FLAG_MUTABLE`, so Play Services can add
the result on Android 12+) to the non-exported `ActivityEstimateReceiver`. The
receiver turns each `ActivityRecognitionResult` into an
[activity estimate](../glossary.md) (`activityEstimateOf`) and saves it with
`goAsync()` in a coroutine. The estimate that belongs to a loc is the latest one
at or before the loc, at most 2 minutes earlier (`estimateFor`).
`ACTIVITY_RECOGNITION` is asked on Start (Android 10+) together with the
location permissions; without it tracking still runs, `start()` returns false,
and the tracking screen says activity isn't recorded. The recorder then tries
again at each loc, so a permission granted while tracking gives estimates about
a loc interval later.

Play Services keeps the registration when the process dies while tracking, and
its next estimate may start the process again. So an estimate that comes in
while nothing is recorded is dropped and ends the updates
(`endUpdatesUnlessRecording`); a recording that resumes after it asks for them anew.

Only these estimates are used, not the transition API below.

## <a id="sampling"></a>Fewer locs where nothing changes
`AdaptiveSource` asks the fused provider (a `LocPoller`) for locs as its `PollPlan` says; when that is, is in the [spec](../specs/adaptive-sampling.md).
- Another `Poll` ends the request and makes a new one. An urgent one takes no loc that Play services already has; a sparse one may, and
  a loc that comes in twice is left out.
- Every loc is delivered at once, never in batches.
- `appVisibility` tells it whether a screen is visible; then locs come at the normal interval, with GPS.
- After a rest it begins anew, at the normal interval.

## <a id="still"></a>No GPS while still
`StillSkippingSource` sits between the `AdaptiveSource` and the recorder.
- **Rest:** once every estimate has been at least `tracking.stillConfidencePercent`
  sure of `STILL` for `tracking.stillMinutes`, and a loc came in meanwhile, it
  removes the location request. A traffic light is too short for that.
- **Go on:** the first estimate that isn't sure requests locs again, also
  *Unknown* or *Tilting*. The start of a ride is noticed as late as Google notices it.
- **Meanwhile** the most accurate loc of the standstill is repeated at the loc
  interval, with the provider `still`. So park pins, stops, the Timeline and
  the backup need no knowledge of the rest, and a ride starts where the
  vehicle stood. A repeated loc is written when an estimate comes in.
- **Locs that move apart** by more than `pins.nearMeters` beyond their accuracy keep GPS from going to rest, whatever the
  estimates say: in a smooth train Google can be sure of *Still*. Once GPS rests there are no locs to tell, so only an
  estimate ends the rest.
- **Silence:** Play services may stop giving estimates during a long
  standstill, on phones that can wake on significant motion, and begins again
  on movement. So GPS keeps resting without estimates, and the repeated locs of that
  time are written on a timer, up to one estimate interval ago. The timer stands still while the phone sleeps and
  catches up after that. *Stop* writes what is still missing, up to the same interval before the stop; only the process
  ending in a sleep can lose it.
- **Start:** each run begins with GPS on, and estimates from before it don't
  count. Without the permission or Play services there are no estimates, so
  GPS never rests.

## <a id="blind"></a>A recording that records nothing
`TrackingService` runs `BlindWatch` beside the recorder. It sets `TrackingState.blindness`, which the banner, the tracking screen and a
notification show, each with what to do. There is one notification about a problem at a time (`TrackingNotifications`); this one goes
when the blindness ends, or with *Stop*.

| `Blindness` | When | A tap opens |
|-------------|------|-------------|
| `LocationOff` | at once when location is switched off, also while GPS rests, until it is on again | the system's location settings |
| `NoBackgroundAccess` | locs are too late in a recording that Android restarted, without "Allow all the time" | the app's settings |
| `NoLocs` | locs are too late otherwise | the tracking screen |

- **Too late** is `tracking.noLocsMinutes` after the next loc was due (by the longer of the two loc intervals), counted from the last *saved* one or the start.
- **Not counted:** the time that GPS rests, and the time that the estimates are sure of *Still* after a first loc: somebody in a basement
  misses nothing. A standstill only pauses the count, or traffic lights would put it off for ever. Before the first loc a standstill does
  count, as Android may be giving the recording none at all, which the user has to know before leaving.
- **No wake-ups:** the count is a coroutine `delay`, which stands still while the phone sleeps, as in Doze, and doesn't see the clock being
  changed. The price: with a sleeping phone the notification comes later than the setting says.
- **Damage to the database** can fail the recording just before `restartApp` ends the process ([data](data.md#a-damaged-database)).
  So the service first waits a few seconds (`outlastRestart`): ending itself would keep Android from resuming the recording, and the
  notification would be wrong a moment later. A problem notification that outlives the process goes when the recording resumes.
- **Sound:** `NoLocs` makes none once the recording has had a loc: mostly that is a garage or a mall. The others do.
- **Not noticed:** GPS that rests although the user left, because Play services gives no more estimates ([silence](#still)).

## Activity Recognition transitions (not used)
[Adaptive sampling](../specs/adaptive-sampling.md#decided-against) does without it.

Google Play Services' Activity Recognition Transition API reports when the user
starts or stops an activity: `IN_VEHICLE`, `ON_BICYCLE`, `WALKING`, `RUNNING`,
`STILL` (each with an ENTER and EXIT event).

- **How it works:** it reads short bursts of motion-sensor data, mainly the
  accelerometer, and classifies them with on-device machine-learning models. On many
  phones this runs on a low-power sensor hub. Google doesn't document which
  other signals it uses.
- **Cost:** very low battery use, and it works without a GPS loc.
- **Latency:** a transition can be reported tens of seconds to a few minutes
  after it happens. So the app should look *back* in its location database
  for the actual spot (for example, where the speed dropped to walking pace)
  rather than use the position at the time of the event.
- **Permission:** `ACTIVITY_RECOGNITION` is a runtime permission on Android 10+.
- **Possible use:** an `IN_VEHICLE` exit or a `WALKING` enter is a candidate
  mode-of-transport change; the filters then confirm it against the GPS track.
