# Spec: Keep tracking in the background

**Status:** built · **Tickets:** T40 [#113](https://github.com/BagelOrb/dude-park/issues/113), DP-5 [#244](https://github.com/BagelOrb/dude-park/issues/244)

## Goal
Once started, tracking goes on until the user stops it, whichever app is in
front, also after the app is closed, the phone restarts or the app is updated. While it runs, its notification with
the *Stop* action is there.

## Out of scope
Starting tracking that the user never started, battery use ([battery](../design/battery.md)), hiding the
notification.

## User stories
1. As a user I can switch to another app, turn the screen off or swipe Dude
   Park from the recent apps, and tracking goes on.
2. If Android ends the app's process while tracking, tracking resumes by
   itself, without opening the app.
3. While tracking, the notification with *Stop* is visible. If I swipe it
   away, it comes back.
4. *Stop*, in the notification or the app, ends tracking for good: nothing
   brings it back until I tap *Start*.
5. If Android doesn't let tracking resume, a notification says so; tapping it
   starts tracking.
6. If tracking fails later on, or is on but records nothing, a notification says so and what to do.

7. After a reboot or an update of the app, tracking resumes if it was on. If it was off, nothing happens. *Resume tracking after a
   restart* in the recording settings turns this off.

## Behaviour details
- **Resuming:** the service is sticky, so Android recreates it, without an
  intent, after ending its process.
- <a id="restart"></a>**After a reboot or an update of the app** Android recreates nothing, so the app remembers what the user wants
  (`TrackingSwitch`): *Start* turns it on and only *Stop* turns it off. So it stays on when tracking ends by itself (location not
  allowed, a provider that fails, a damaged database, a crash), and the next restart tries again or says why it can't.
- **With the setting off** a restart ends tracking as *Stop* does, without a notification. Turning the setting on later doesn't bring back
  tracking from before that restart.
- **After a *Force stop*** Android doesn't let an app start itself, so tracking stays off and the banner on Home says so. Android 15 and
  later tell the app of a reboot once the user opens it again, and then it resumes.
- **Background location:** a service that Android recreates while the app isn't
  visible, or that starts after a reboot or an update, can be refused location without "Allow all the time"
  (`ACCESS_BACKGROUND_LOCATION`); with it that is less likely, not impossible. Tracking starts and runs without it. While it
  is missing, the Status tab says that tracking may not resume, with a button to
  the app's system settings (Android 11+ grants it only there).
- **Notification:** Android 13+ lets the user swipe away the notification of a
  running service; the service then shows it again. With the notification
  permission denied Android shows none; tracking still works, and the Status
  tab says so with the same button.
- **Not resumed:** when Android refuses the service, it stops with
  `TrackingFailure.NotResumed`, and a tap on the notification about it starts tracking. If that is refused too, or location isn't
  allowed any more (`PermissionRevoked`), a tap opens the app.
- **Records nothing:** see [location](../design/location.md#blind).

## Ticket
### T40: Keep tracking in the background · #113
**Blocked by:** nothing. One PR with everything above but resuming after a restart.

### DP-5: Tracking comes back after a reboot or an app update · #244
**Blocked by:** T40.

## Done when
Both are merged with green checks.
