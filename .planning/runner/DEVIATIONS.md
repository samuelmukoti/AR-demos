# Kitewake · deviations from PLAN.md

One line each. Pragmatic calls made during implementation, and anything cut.

- Engine: metre points (1/m) are not multiplied by the chain or Duet; only event points (spools, rows, turns, grazes, overflow) are.
- Engine: a fork with no choice is an ordinary impact, so an active Shell or hit immunity absorbs it (the plan says "costs a hit"); it still breaks no chain when protected.
- Engine: a "perfect turn" (seam pulse) is defined as taking the gold branch.
- Engine: when the centre lane is blocked both neighbours are equally central, so the tie goes to the row-parity side (even row id → left), the same side the spool trail uses.
- Engine: with the specified dimensions a comb can never be grazed (folded crown 0.38 vs comb edge 0.62 = 0.24 m > 0.12 m); kept as specified rather than changing the geometry.
- Engine: stance changes split at tick boundaries (a command takes effect at the start of its tick, expiry after that tick's sweep), which keeps the swept test exact and linear inside each tick.
- Engine: training also freezes on the Shell activation prompt (31.5 s) and on the first fork (36 s), so every teaching beat waits for the player; auto-demonstration after 3 s (180 frozen ticks) covers both.
- Engine: dwell (eye/head) commands are passed to `Run.tick` separately from direct commands instead of through one mixed list, so "direct beats dwell" holds even inside one tick.
- Engine: hand recogniser waits for 50 ms of fresh history after any evidence reset before it can classify, so a reacquired or gap-split hand never produces a flick from a position jump.
- Engine: pinch is also suppressed while the hand is displaced more than 35 mm from rest (plan: "palm within 35 mm of rest"), and while a flick is latched.
- Recipes: the visible-part budget is computed as all always-on pools + 4 obstacle rows of the heaviest template + 12 of the heaviest reward + one floater variant = 198 parts (≤ 200); spools and capsules are 2 parts each and masts 1 part to fit.
- Recipes: 91 pooled roots in total (≤ 96).
