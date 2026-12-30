# Spec: Notification after parking

**Status:** built · **Ticket:** [#234](https://github.com/BagelOrb/dude-park/issues/234)

## Goal
A wrong parking is easiest to put right while one still stands near it. So the app says what it made of a trip as soon as that has ended,
without being opened. It states where the vehicle is and asks nothing: *"Was this your car?"* after every bus ride was
[rejected](tracked-vehicles.md#out-of-scope).

## Out of scope
- An address: looking it up would send the place to a server. A map in the notification.
- *Navigate* in the notification: that is wanted later, and then Home has it.
- Problems with tracking, which have a channel of their own.

## User stories
1. I park and walk off. A few minutes later: *Red car parked · 180 m away at 14:37*.
2. I still stand at the car and it says 400 m. I press *Change location* and am in the editor for that parking.
3. I want to add a photo. I tap the notification and have the details of the parking.
4. I drive off again, and the notification is gone.

## What it says
| | Title | Text | Tap | Button |
|-|-------|------|-----|--------|
| Tracked vehicle | *Red car parked* | *180 m away at 14:37* | the details on Home | *Change location*, on Home |
| Guess | *Drive ended*, *Bicycle ride ended* | *Parked vehicle 180 m away at 14:37* | the same | the same |

The time in its header is that of the parking. The distance is from the newest loc, with its time, so it doesn't become untrue while one
walks on. Of a guess only the trip is known, so the title is about that.

## When it appears
- **As soon as the pin is set:** a trip has ended after `pins.minStopMinutes` without the vehicle, or when tracking is stopped. A later look can still withdraw the pin; waiting
  until it can't (over half an hour) would miss the point, so the notification follows instead.
- **Only for a pin that a look has just added.** A pin that was there is no news, so neither a restart of the process nor a restore brings a notification.
  What a look after a restore or a merged activity period adds isn't announced either, as that decides the past anew.
- **Not after damage to the database** either: one from before goes, as its pin is no longer there, and restoring the copy brings none.
- **Not when it is late:** a trip that is only found more than `pins.notifyLateMinutes` (30) after it could be known to have ended, as when the app was
  gone for hours, gives none. One that ended just before the app came back does.
- **Not for what the user set.**

## For which vehicles
- **Tracked vehicles**, with a sound, unless the phone is still there (within `pins.nearMeters` of the pin) when the parking is noticed: that can be a jam or
  a ferry, with the driver at the wheel. Then it stands there silently, and walking away later makes no sound either.
- **A guess only while Home has no tracked vehicle to show**, parked or left, and guesses are shown (`pins.showGuesses`), without a sound. Then the guess is Home's
  answer, also when a vehicle is tracked whose place isn't known, as after its only parking was removed. With a tracked vehicle on Home, a trip with something else is mostly a bus, and
  somebody who commutes by bus would hear about it every day.
- When a bus takes the pin of the car, it is about the car, and wrong: just what *Change location* is for.

## One, that follows
- **There is one notification, about the newest parking.** With several vehicles the last one parked replaces the one before; Home has them all.
  A pin that is added later for an earlier parking replaces nothing.
- It follows its parking without a sound: moved or given another name, it says so; when the vehicle leaves, or the pin is withdrawn, removed or no
  longer shown on Home, it goes.
- When another pin takes the place of one for the same trip (a drive that turns out to be a ride), the notification is about the new one: again without a
  sound if the one before was heard, also when it was swiped away since. If that one was silent or not announced, as at a short stop on the way, the new one
  follows the rules above, so the real parking is heard.
- **Known limit:** after a stop of about five minutes at the vehicle, driving off can give one sound for that stop, before the real parking gives its own.
  The stop was announced silently, and gets another pin, with an earlier time, when the drive goes on.
- Swiped away, it stays away until the next parking. Tapping it or its button takes it away too.
- Which parking it is about, and whether that was heard, is kept in the notification itself, so it is still followed after a restart of the process. Of one
  that was swiped away before the restart nothing is known any more: a correction then can be heard.

## Opening the app
Both ways lead to Home, from whatever screen was open and also when the app wasn't running, with that parking chosen. If it is gone by then, Home just shows its answer. Going back
from *Change location* leads to the details. Reopening the app from the recents list doesn't repeat it.

## Turning it off
- `pins.notify` (on), in *Detection settings*: off, there is none, and one that is there goes.
- Its own Android channel, *Parkings*, so its sound can be changed without touching those of tracking.
- Without the notification permission there is none, and nothing else changes. The app asks for it when tracking is started and not again here;
  what was parked meanwhile isn't announced afterwards.
- With `pins.automatic` off the app sets no pins, so there is nothing to announce.

## Done when
Ending a trip gives one notification; *Change location* opens the editor for that parking.
