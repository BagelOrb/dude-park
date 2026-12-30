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
| Google RIGHT, after | 38.8 | 2.6 | 771.9 | 93.7 | 53.2 | 9.9 |
| Google VAGUE, before | 59.9 | 0.0 | 1335.7 | 111.6 | 59.6 | 17.0 |
| Google VAGUE, after | 31.9 | 13.7 | 563.8 | 97.3 | 45.4 | 7.4 |
| Google LATE, before | 59.9 | 0.0 | 1336.1 | 111.6 | 59.6 | 17.0 |
| Google LATE, after | 32.4 | 13.5 | 579.4 | 97.7 | 45.8 | 7.6 |
| Google SILENT, before | 60.2 | 0.0 | 1344.2 | 60.2 | 59.8 | 16.8 |
| Google SILENT, after | 42.5 | 0.0 | 854.6 | 42.5 | 42.2 | 10.7 |
| all, before | 56.7 | 0.0 | 1243.0 | 95.7 | 59.3 | 15.7 |
| all, after | 36.4 | 7.4 | 692.5 | 82.8 | 46.6 | 8.9 |

*GPS on* and *mAh* are estimates; see [below](#the-estimate). The days have much coming and going; on a quiet day the rest while still saves more, before and after.

| GPS asked per hour of | before | after | after, without GPS |
|---|--:|--:|--:|
| vehicle | 60.0 | 49.7 | 0.4 |
| bicycle | 60.4 | 59.9 | 0.8 |
| on foot | 60.8 | 51.8 | 1.8 |
| still | 54.9 | 28.3 | 10.7 |

Rides in town and by bicycle save next to nothing, on purpose: that is where parkings are.

| Parkings | Found | Missed | Extra pins | Metres off | Minutes until found | Right class, % |
|---|--:|--:|--:|--:|--:|--:|
| Google RIGHT, before | 283 of 300 | 17 | 147 | 35.6 | 5.5 | 97.9 |
| Google RIGHT, after | 284 of 300 | 16 | 142 | 34.7 | 5.5 | 97.8 |
| Google VAGUE, before | 271 of 300 | 29 | 187 | 36.2 | 5.4 | 92.5 |
| Google VAGUE, after | 270 of 300 | 30 | 181 | 34.6 | 5.3 | 91.9 |
| Google LATE, before | 276 of 300 | 24 | 185 | 41.2 | 5.6 | 92.3 |
| Google LATE, after | 277 of 300 | 23 | 179 | 41.1 | 5.7 | 91.4 |
| Google SILENT, before | 276 of 300 | 24 | 177 | 39.1 | 5.3 | 91.1 |
| Google SILENT, after | 273 of 300 | 27 | 186 | 37.7 | 5.3 | 90.7 |
| all, before | 1106 of 1200 | 94 | 696 | 38.0 | 5.4 | 93.4 |
| all, after | 1104 of 1200 | 96 | 688 | 37.0 | 5.5 | 92.9 |
| bicycle-commute, before | 158 of 160 | 2 | 2 | 59.2 | 5.7 | 97.8 |
| bicycle-commute, after | 156 of 160 | 4 | 4 | 55.4 | 5.7 | 97.4 |
| car-errands, before | 221 of 240 | 19 | 18 | 51.6 | 5.4 | 95.3 |
| car-errands, after | 220 of 240 | 20 | 17 | 54.7 | 5.4 | 94.8 |
| motorway, before | 77 of 80 | 3 | 3 | 68.2 | 5.5 | 97.0 |
| motorway, after | 77 of 80 | 3 | 3 | 63.7 | 5.6 | 97.0 |
| traffic-jam, before | 19 of 80 | 61 | 102 | 57.8 | 5.4 | 54.7 |
| traffic-jam, after | 22 of 80 | 58 | 83 | 60.1 | 5.7 | 53.9 |
| park-and-ride, before | 153 of 160 | 7 | 88 | 60.4 | 5.5 | 96.8 |
| park-and-ride, after | 152 of 160 | 8 | 88 | 54.7 | 5.4 | 96.1 |
| fast-bicycle, before | 160 of 160 | 0 | 0 | 6.0 | 5.5 | 98.2 |
| fast-bicycle, after | 160 of 160 | 0 | 0 | 7.0 | 5.4 | 97.5 |
| racing-bicycle, before | 159 of 160 | 1 | 2 | 6.6 | 5.3 | 98.3 |
| racing-bicycle, after | 159 of 160 | 1 | 4 | 7.6 | 5.4 | 97.5 |
| late-google, before | 159 of 160 | 1 | 1 | 23.0 | 5.2 | 97.9 |
| late-google, after | 158 of 160 | 2 | 2 | 21.3 | 5.3 | 97.0 |

Days without a parking of one's own are left out. The jam was, and is, a known weakness. The real tracks are counted in CI, in the summary of the job `real-tracks`.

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
