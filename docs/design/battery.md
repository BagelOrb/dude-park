# Battery

There is no equipment to measure the drain, so nothing here is measured on a phone. What the code asks of the phone is **counted**; seconds of
GPS and mAh are **estimates** from that.

## What costs battery
- **GPS**, by far the most: how often it is asked, and how long it then searches. The app asks through the fused provider, from a foreground service ([location](location.md)):
  - every minute where something may change, at high accuracy;
  - every two minutes in fast travel, on a walk that goes on and while the user stays in one place, there mostly without GPS
    ([adaptive sampling](../specs/adaptive-sampling.md));
  - not at all while the activity estimates are sure of *Still* ([how](location.md#still)).
- **Wake-ups:** each loc and each activity estimate (one a minute) wakes the app. After a loc it also looks for parkings.

## Before and after
`PollingTest` counts it with the app's own code, on the [test journeys](../development/test-journeys.md): 20 runs of each made-up day, with each of four kinds of Google.
*Before* is a loc every minute unless the user is surely still. Run it again after a change of the sampling and update these tables
(`build/scenarios/polling.md`):
```
./gradlew testDebugUnitTest --rerun --tests '*PollingTest'
```

| Per hour | GPS asked | Asked without GPS | GPS on, s (est.) | Wake-ups | Locs | mAh (est.) |
|---|--:|--:|--:|--:|--:|--:|
| Google RIGHT, before | 46.9 | 0.0 | 955.8 | 99.2 | 58.1 | 12.2 |
| Google RIGHT, after | 39.2 | 2.2 | 782.3 | 93.6 | 53.0 | 10.1 |
| Google VAGUE, before | 59.9 | 0.0 | 1335.7 | 111.6 | 59.6 | 17.0 |
| Google VAGUE, after | 36.7 | 8.0 | 705.8 | 96.5 | 44.2 | 9.1 |
| Google LATE, before | 59.9 | 0.0 | 1336.1 | 111.6 | 59.6 | 17.0 |
| Google LATE, after | 37.3 | 7.9 | 720.8 | 96.9 | 44.6 | 9.3 |
| Google SILENT, before | 60.2 | 0.0 | 1344.2 | 60.2 | 59.8 | 16.8 |
| Google SILENT, after | 42.5 | 0.0 | 854.6 | 42.5 | 42.2 | 10.7 |
| all, before | 56.7 | 0.0 | 1243.0 | 95.7 | 59.3 | 15.7 |
| all, after | 38.9 | 4.5 | 765.9 | 82.4 | 46.0 | 9.8 |

*GPS on* and *mAh* are estimates; see [below](#the-estimate). The days have much coming and going; on a quiet day the rest while still saves more, before and after.

| GPS asked per hour of | before | after | after, without GPS |
|---|--:|--:|--:|
| vehicle | 60.0 | 49.8 | 0.3 |
| bicycle | 60.4 | 60.3 | 0.5 |
| on foot | 60.8 | 52.2 | 1.2 |
| still | 54.9 | 31.9 | 6.5 |

What asking without GPS gives depends on the phone and the place. The tables above and below are of a phone with good Wi-Fi locs; this one compares:

| Without GPS the phone finds | GPS asked per hour | GPS on, s per hour (est.) | mAh per hour (est.) | Found | Extra pins | Metres off | Minutes until found |
|---|--:|--:|--:|--:|--:|--:|--:|
| every minute (before) | 56.7 | 1243.0 | 15.7 | 1106 of 1200 | 696 | 38.0 | 5.4 |
| wifi | 38.9 | 765.9 | 9.8 | 1104 of 1200 | 687 | 37.1 | 5.5 |
| cell towers | 42.5 | 869.5 | 11.1 | 1100 of 1200 | 693 | 36.6 | 5.5 |
| none | 42.0 | 854.4 | 10.9 | 1096 of 1200 | 706 | 36.6 | 5.5 |

Where the network can't place the phone, GPS stays on for the rest of the stay, so that saves less. One coarse loc on Wi-Fi does the same: how often that
happens (here one in twenty) is a guess.

Rides in town and by bicycle save next to nothing, on purpose: that is where parkings are.

| Parkings | Found | Missed | Extra pins | Metres off | Minutes until found | Right class, % |
|---|--:|--:|--:|--:|--:|--:|
| Google RIGHT, before | 283 of 300 | 17 | 147 | 35.6 | 5.5 | 97.9 |
| Google RIGHT, after | 284 of 300 | 16 | 142 | 34.8 | 5.5 | 97.8 |
| Google VAGUE, before | 271 of 300 | 29 | 187 | 36.2 | 5.4 | 92.5 |
| Google VAGUE, after | 269 of 300 | 31 | 181 | 35.5 | 5.3 | 92.0 |
| Google LATE, before | 276 of 300 | 24 | 185 | 41.2 | 5.6 | 92.3 |
| Google LATE, after | 278 of 300 | 22 | 178 | 40.4 | 5.7 | 91.5 |
| Google SILENT, before | 276 of 300 | 24 | 177 | 39.1 | 5.3 | 91.1 |
| Google SILENT, after | 273 of 300 | 27 | 186 | 37.7 | 5.3 | 90.7 |
| all, before | 1106 of 1200 | 94 | 696 | 38.0 | 5.4 | 93.4 |
| all, after | 1104 of 1200 | 96 | 687 | 37.1 | 5.5 | 93.0 |
| bicycle-commute, before | 158 of 160 | 2 | 2 | 59.2 | 5.7 | 97.8 |
| bicycle-commute, after | 156 of 160 | 4 | 4 | 54.2 | 5.7 | 97.5 |
| car-errands, before | 221 of 240 | 19 | 18 | 51.6 | 5.4 | 95.3 |
| car-errands, after | 221 of 240 | 19 | 15 | 55.8 | 5.4 | 94.8 |
| motorway, before | 77 of 80 | 3 | 3 | 68.2 | 5.5 | 97.0 |
| motorway, after | 77 of 80 | 3 | 3 | 64.1 | 5.6 | 96.9 |
| traffic-jam, before | 19 of 80 | 61 | 102 | 57.8 | 5.4 | 54.7 |
| traffic-jam, after | 22 of 80 | 58 | 83 | 60.1 | 5.7 | 53.9 |
| park-and-ride, before | 153 of 160 | 7 | 88 | 60.4 | 5.5 | 96.8 |
| park-and-ride, after | 151 of 160 | 9 | 89 | 54.6 | 5.4 | 96.0 |
| fast-bicycle, before | 160 of 160 | 0 | 0 | 6.0 | 5.5 | 98.2 |
| fast-bicycle, after | 160 of 160 | 0 | 0 | 6.8 | 5.5 | 97.6 |
| racing-bicycle, before | 159 of 160 | 1 | 2 | 6.6 | 5.3 | 98.3 |
| racing-bicycle, after | 159 of 160 | 1 | 4 | 7.6 | 5.4 | 97.5 |
| late-google, before | 159 of 160 | 1 | 1 | 23.0 | 5.2 | 97.9 |
| late-google, after | 158 of 160 | 2 | 2 | 21.2 | 5.3 | 97.1 |

Days without a parking of one's own are left out. The jam was, and is, a known weakness.

### On real tracks
Counted on 30 December 2026 (loc errors and Google's estimates are made up, the rest is real; GPS time is an estimate):

| Google | Sampling | GPS asked per hour | GPS on, s per hour (est.) | Cars found | Bicycles found | Pins | Right |
|---|---|--:|--:|--:|--:|--:|--:|
| vague | every minute | 60.1 | 480 | 9 of 16 | 9 of 11 | 1477 | 80.6 % |
| vague | adaptive | 51.5 | 412 | 9 of 16 | 8 of 11 | 1495 | 83.2 % |
| silent | every minute | 60.1 | 480 | 6 of 16 | 6 of 11 | 1635 | 60.3 % |
| silent | adaptive | 57.3 | 459 | 7 of 16 | 6 of 11 | 1654 | 60.7 % |

That saves 14 % and 5 %, less than on the made-up days: these tracks are mostly of moving, and staying is where most is saved.

The job `real-tracks` counts the same on the [real tracks](../development/test-journeys.md#real-tracks), in its log and its summary.

### The estimate
- A loc outdoors keeps GPS on for 8 s: what a Samsung S2 took on average, asked every 30 s on the road
  ([arXiv 1409.2264](https://arxiv.org/abs/1409.2264), read as a summary only). Another study gives 0.5 to 20 s for a GPS that was on shortly before
  ([arXiv 1910.13041](https://arxiv.org/abs/1910.13041), idem).
- Indoors, or in a tunnel, it is on for 30 s: an assumption. GPS then mostly finds nothing, and Play services gives up at some point.
- 8 s of GPS cost 0.1 mAh, a loc without GPS or an estimate 0.005 mAh: the settings `battery.mahPerLoc` and `battery.mahPerEstimate`, which are guesses. The
  phone of the first study took 425 mW, which would be about 0.25 mAh for 8 s. So the mAh can be off several times; the ratio of before and after less so.
- Google's own advice is what this follows: [balanced priority hardly uses GPS, and high accuracy in the background drains the battery](https://developer.android.com/develop/sensors-and-location/location/battery).

## Battery use (developer mode)
Settings › Advanced › **Battery use** estimates what recording took in the last
24 hours, in percent of this phone's battery (`BatteryViewModel`, `batteryUseOf`):

`(polled locs × battery.mahPerLoc + estimates × battery.mahPerEstimate) / capacity`

- The capacity is the charge left (`BATTERY_PROPERTY_CHARGE_COUNTER`) over the
  battery level, or `battery.capacityMah` where the phone doesn't tell.
- A repeated loc (provider `still`) costs nothing. A loc without GPS counts as one with: the log doesn't tell them apart.
- The two costs are guesses, not measurements. So the screen is good for
  comparing days, less for the true drain. The GPS check, the map and the rest of the app
  aren't counted.
