# Battery

> **MUST FIX before any real-world use.** The POC knowingly drains the
> battery. This is the single most important open problem of the app.

## Current state (POC)
- High-accuracy fused location every 60 s from a foreground
  service ([location](location.md)). While the user moves, this keeps GPS
  powered most of the time and wakes the device every minute.
- While the activity estimates are sure of *Still*, GPS is not polled at all
  ([how](location.md#still)). The estimates themselves go on: they are cheap,
  and one of them starts GPS again.
- Accepted on purpose so we can collect real data and see it on a map first.

## Direction for the fix
- Let Activity Recognition (cheap, accelerometer-based) decide *when* GPS is
  needed: poll fast only around likely mode changes. Not polling while
  *Still* is built.
- Use balanced/low-power priorities and batched updates
  (`setMaxUpdateDelayMillis`) where precision isn't needed.
- Measure before and after: battery drain per hour with Battery Historian or
  `adb shell dumpsys batterystats`, documented here.

Tracked at the top of [TODO.md](../../TODO.md).
