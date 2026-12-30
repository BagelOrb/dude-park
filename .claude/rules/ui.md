---
paths:
  - "app/src/main/java/**/*Screen.kt"
  - "app/src/main/java/**/*Sheet.kt"
  - "app/src/main/java/**/*Dialog*.kt"
  - "app/src/main/java/**/*Banner.kt"
  - "app/src/main/java/**/*Cards.kt"
  - "app/src/main/java/**/*Graph.kt"
  - "app/src/main/java/**/ui/**/*.kt"
  - "app/src/main/java/**/feature/map/parkings/*.kt"
  - "app/src/main/res/values/strings.xml"
---

# This file is part of what the user sees
- Changing what the user sees or does? Use the `ux` skill first (`docs/design/ux.md`). A refactoring needs none of it.
- Finding the parked vehicle comes first: nothing may add a press, a choice or a line to read to it.
- Look at the result before saying it is done: `scripts/ui-shots.py <TestClass>`, then open the pictures.
