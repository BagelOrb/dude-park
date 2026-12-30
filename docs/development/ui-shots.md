# Pictures of the screens

`scripts/ui-shots.py` shows what the app looks like without a phone or emulator, so that an agent can look at what it made.

```
scripts/ui-shots.py HomeContentTest                          # the screens of one test class or package
scripts/ui-shots.py --looks light,dark,large HomeContentTest # also dark, and with text at twice the size
scripts/ui-shots.py                                          # all, about 40 s per look once compiled
```

Each screen gives three files in `app/build/ui-shots/<look>/`, which isn't in git:

| File | For |
|------|-----|
| `home.png` | Judging: what does one see first, what is unclear? |
| `home.annotated.png` | Pointing at an element by its number. One inside another may have none; say its `bounds` then |
| `home.uitree.json` | Exact facts, one element per line: `n`, text, role, actions and `bounds` in pixels (2 per dp). `grep` it before and after a change to prove that something moved; note the numbers before the next run, which empties the folder of that look |

It also lists what is **suspect**: something pressable without a name for a screen reader, or drawn smaller than Material draws anything.
That is a hint, and a screen without hints isn't thereby good.

## Adding a screen or state
A test of the kind `screen` shows it with `ComposeHost { TestTheme { … } }` and calls `host.shoot("home-empty")`. In a normal test run
that does nothing. Give a new state its own picture; the names are shared by all tests, so start with the screen's.

## What they don't show
- The map: Home has an empty background there. How pins look is in `pin-*.png`.
- Where a dialog or menu is on the screen: `shoot` pictures only its window, without the numbers, and `large` has no effect on it.
- The right day beside a time: the test's clock differs from the made-up data, so *Wed* or a full date can stand where the phone says
  "2 hours ago".
- Movement, dragging, the keyboard and the system bars.

The pictures aren't compared with earlier ones: nothing fails when a screen changes.

It is [Roborazzi](https://github.com/takahirom/roborazzi) on Robolectric, called by `shoot` in `core/testing/Screenshots.kt`.
