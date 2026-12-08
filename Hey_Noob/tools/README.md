# Level-check tools

Small desktop-compilable C tools for checking levels against the two
guarantees in the Gameplay Direction brief:
1. Every level must be solvable (`hn_validate_level`, existed already).
2. Every level must have only one intended solution -- no locked door can
   be walked around (`hn_validate_no_shortcuts`, added alongside these
   tools).

Same spirit as the existing "smoke-compiled on gcc" checks documented in
`docs/VERIFICATION.md` -- no Android SDK/NDK, no device/emulator needed.
Both compile and run in seconds against a stock Linux/macOS `gcc`.

## test_no_shortcuts.c

A correctness proof for `hn_validate_no_shortcuts`, not a level checker --
it builds two tiny synthetic levels by hand (a true 1-tile-wide locked door
with no way around it, and the same layout with a 1-tile-high gap punched
in the ceiling that lets the player hop clean over the door) and asserts
the function gets the verdict right on both. Run this after touching
`hn_validate.c` to confirm the algorithm itself still behaves correctly
before trusting its output on real levels.

```
gcc -std=c11 -D_POSIX_C_SOURCE=200809L -Iapp/src/main/cpp/include \
  tools/test_no_shortcuts.c \
  app/src/main/cpp/src/hn_validate.c \
  app/src/main/cpp/src/hn_physics.c \
  app/src/main/cpp/src/hn_math.c \
  -lm -o /tmp/test_no_shortcuts
/tmp/test_no_shortcuts
```

Expect `ALL ASSERTIONS PASSED` and exit code 0.

## check_levels.c

The actual level checker. Loads every `*.json` in a levels directory
through the real JSON loader (`hn_level_from_json` -- the same code path
the shipped app uses, not a reimplementation) and runs both validators
against each one, printing any level that's unsolvable or has a
bypassable door.

```
gcc -std=c11 -D_POSIX_C_SOURCE=200809L -Iapp/src/main/cpp/include \
  tools/check_levels.c \
  app/src/main/cpp/src/hn_level.c \
  app/src/main/cpp/src/hn_validate.c \
  app/src/main/cpp/src/hn_physics.c \
  app/src/main/cpp/src/hn_math.c \
  app/src/main/cpp/src/hn_alloc.c \
  app/src/main/cpp/src/hn_str.c \
  app/src/main/cpp/src/hn_log.c \
  app/src/main/cpp/src/hn_hash.c \
  app/src/main/cpp/src/hn_logic.c \
  -lm -o /tmp/check_levels

/tmp/check_levels app/src/main/assets/levels
```

Run this after any batch level regeneration (e.g. after touching
`scripts/generate_levels_v2.py`) to confirm nothing broke, and any time a
level design adds a locked door (`HN_ENT_DOOR`) to confirm it's actually
load-bearing.

### Current result on the shipped 500 levels (checked when these tools
were added)

```
Levels checked:       500
Parse failures:       1   (900.json -- a separate dev "Lab: Trigger
                            System" level, not part of the 000-499 set;
                            unrelated to this check, not yet investigated)
Unsolvable levels:    0
Levels with a found bypassable gate: 0
```

The 0 bypassable-gate count is expected, not a sign the check does
nothing: the shipped levels currently use zero `HN_ENT_DOOR` entities (only
checkpoints), so there's nothing to bypass yet. This tool becomes load-
bearing the moment a level design adds a locked-door gate -- run it then.

### Why checkpoints aren't checked

`HN_ENT_CHECKPOINT` is deliberately excluded from the shortcut check. A
checkpoint is a respawn point, not a gate -- it's normal and fine for a
level (especially an open boss arena) to let the player walk past one
without stepping on it. Only `HN_ENT_DOOR` is checked, since a door is the
one entity that's actually meant to block movement until unlocked.
