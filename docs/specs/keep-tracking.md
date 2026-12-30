# Spec: Keep tracking in the background

**Status:** built · **Ticket:** T40 [#113](https://github.com/BagelOrb/dude-park/issues/113)

## Goal
Once started, tracking goes on until the user stops it, whichever app is in
front and also after the app is closed. While it runs, its notification with
the *Stop* action is there.

## Out of scope
Starting tracking by itself (at first launch, after a reboot or after an app
update), battery use ([battery](../design/battery.md)), hiding the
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
5. If Android refuses the service it recreated, a notification says so; tapping it
   opens the app.

6. If tracking fails later on, or is on but records nothing, a notification says so and what to do.

## Behaviour details
- **Resuming:** the service is sticky, so Android recreates it, without an
  intent, after ending its process. A *Force stop* by the user ends it for good.
- **Background location:** a service that Android recreates while the app isn't
  visible can be refused location without "Allow all the time"
  (`ACCESS_BACKGROUND_LOCATION`); with it that is less likely, not impossible. Tracking starts and runs without it. While it
  is missing, the Status tab says that tracking may not resume, with a button to
  the app's system settings (Android 11+ grants it only there).
- **Notification:** Android 13+ lets the user swipe away the notification of a
  running service; the service then shows it again. With the notification
  permission denied Android shows none; tracking still works, and the Status
  tab says so with the same button.
- **Not resumed:** when Android refuses the restarted service, it stops with
  `TrackingFailure.NotResumed` (or `PermissionRevoked` if location isn't allowed any more), and a notification that opens the app says so.
- **Records nothing:** see [location](../design/location.md#blind).

## Ticket
### T40: Keep tracking in the background · #113
**Blocked by:** nothing. One PR with everything above.

## Done when
T40 is merged with green checks.
