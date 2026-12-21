# Battery

> **MUST FIX before any real-world use.** The POC knowingly drains the
> battery. This is the single most important open problem of the app.

## Current state (POC)
- High-accuracy fused location every 60 s, continuously, from a foreground
  service ([location](location.md)). This keeps GPS powered most of the time
  and wakes the device every minute, whatever the user is doing.
- Accepted on purpose so we can collect real data and see it on a map first.

## Direction for the loc
- Let Activity Recognition (cheap, accelerometer-based) decide *when* GPS is
  needed: poll fast only around likely mode changes, slowly or not at all
  while `STILL`.
- Use balanced/low-power priorities and batched updates
  (`setMaxUpdateDelayMillis`) where precision isn't needed.
- Measure before and after: battery drain per hour with Battery Historian or
  `adb shell dumpsys batterystats`, documented here.

Tracked at the top of [TODO.md](../../TODO.md).
