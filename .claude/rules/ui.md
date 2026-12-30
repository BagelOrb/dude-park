---
paths:
  - "app/src/main/java/**/feature/**/*.kt"
  - "app/src/main/java/**/ui/**/*.kt"
  - "app/src/main/java/**/*Graph.kt"
  - "app/src/main/res/values/strings.xml"
---

# This file may decide what the user sees
- Changing what the user sees or does? Use the `ux` skill first (`docs/design/ux.md`). Anything else needs none of this.
- Finding the parked vehicle comes first: nothing may add a press, a choice or a line to read to it.
- Look at the result before saying it is done: `scripts/ui-shots.py <TestClass>`, then open the pictures.
