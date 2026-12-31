# Who uses it, and for what

What a UX decision is weighed against. Read it before designing or judging a screen. It is taken from the specs and the
[decision log](../decisions.md); what nobody has said is under [Assumed](#assumed).

## The user
Somebody with one or more vehicles (own, borrowed or rented; a car, a bicycle or anything else) who wants to know where they left
one. They don't think about locs, trips, classes or detection, and never need to.

## When the app is opened
- **On foot, outside, about to leave.** One hand, a glance, sunlight or a dark car park, poor GPS and maybe no network. By far the most
  important moment.
- **Just parked**, to add a level, a row or a photo, before walking off.
- **When the app was wrong**, already annoyed. Putting it right has to be quick and must not feel like an accusation or a form.
- **At home, once**, to add a vehicle or allow tracking.
- **Developing the app.** Raw data, GPS check and fine-tuning, in developer mode only.

## Tasks, most important first
The nodes are those of [Navigation](../design/navigation.md), which also has the presses.

| | Task | Done when | Way |
|-|------|-----------|-----|
| 1 | Find my vehicle | I see where it is and can walk there | open → `m_answer` → *Navigate* |
| 2 | Find another of my vehicles | the same, for that one | `m_answer` → chip or pin → `m_details` |
| 3 | Put a wrong place right | the pin is where it really is | `m_answer` → `o_vehicle_menu` → `m_location` → *Set here* |
| 4 | Put a wrong vehicle right | both pins are right again | `m_answer` → `o_vehicle_menu` → `o_swap` |
| 5 | Remember the exact place | the note or photo is there when I come back | `m_details` → *Parking situation* |
| 6 | Get tracking going again | the banner is gone | `m_answer` → `s_tracking` |
| 7 | Add a vehicle | it is on Home with its own look | `m_answer` → `s_add` |
| 8 | Look up where it was before | I found that trip | `m_answer` → `o_vehicle_menu` → `s_history` → `m_trip` |
| 9 | Put a missed or wrong trip right | it is of the right vehicle | `o_vehicle_menu` → `s_history` → *All trips* → `m_trip` → the vehicle |
| 10 | Tell somebody else where it is | they have the place and my note in a message | `m_answer` → `m_details` → share icon → `x_share` |
| 11 | Stop following a vehicle | it is off Home, and its history is still there | `m_answer` → `o_vehicle_menu` → `o_delete` → *Delete* |

Task 1 pays for nothing: a change for any other task may not add a press, a choice or a line to read to it.

## What they fear
- Being sent to the wrong place: the app shows by the look of a pin how sure it is, and never claims more than it knows.
- Losing something they entered: the aim is that what is changed can be undone, and what can't
  is asked first (*Reset all* in Settings does neither yet).
- An empty battery, and somebody else seeing where they have been: the log stays on the phone unless they share it.

## Assumed
Nobody has said these; the owner can correct them here.
- The user has used other apps with a map.
- The app is opened a few times a week for a few seconds, so nothing learnt last time can be counted on.
- Some users have large text on.

The app isn't made for use with a screen reader (the owner's choice, [decision log](../decisions.md)).
