# Verification notes

This documents what was validated during the initial build and what to run
before shipping.

## Automated checks performed

* **Level integrity** — all 500 generated levels were validated: each parses as
  JSON, contains a player spawn (kind 1) and a real exit (kind 2), and its
  run-length-encoded tile grid decodes to ≤ `w*h` tiles. **Result: 0 malformed.**
* **Difficulty curve** — verified the ramp across worlds:
  60 levels at difficulty 0, 105 at 1, 155 at 2, 180 at 3 (nightmare), with a
  breather every 10th level.
* **DLC packaging** — `pack_levels.py` builds 10 `.hnpack` archives with real
  SHA-256 hashes and a server manifest the client can consume.
* **Native C core** — the engine was smoke-compiled on a desktop toolchain
  (`gcc -std=c11 -Iinclude`). This caught and fixed several real issues:
  1. a type/function name collision (`hn_game` was both a struct and an
     accessor — renamed to `hn_game_instance()`),
  2. `hn_player.h` using `hn_physbody` without including `hn_physics.h`,
  3. missing `<string.h>`/`<stdlib.h>` in `hn_str.c`,
  4. `_POSIX_C_SOURCE` needed for `clock_gettime` in `hn_timer.c` (now also set
     globally in CMake),
  5. `hn_entity.c`, `hn_enemy.c`, `hn_collision.c`, `hn_camera.c` missing math
     includes,
  6. a `want` variable used out of scope in `hn_player.c`,
  7. the JNI file using a C++-only export macro and calling `hn_native_*`
     before declaration (now includes `hn_jni.h`, uses `JNIEXPORT`/`JNICALL`).

## What still needs a device/emulator

The following require the Android SDK/NDK and can't be exercised on a desktop:

* Full `:app:assembleDebug` (Kotlin + AGP + CMake for all four ABIs).
* Instrumented UI tests (Espresso) — none are included yet; add as needed.
* GLES rendering path and the real per-frame native step on-device.

Run before shipping:
```
./gradlew :app:testDebugUnitTest      # unit tests (JVM)
./gradlew :app:lintDebug              # Android lint
./gradlew :app:assembleDebug          # full build incl. native
```

## Known intentional stubs

These are deliberate extension points, not bugs:

* The native `hn_native_render*` functions return a cleared framebuffer; the
  GLES renderer draws it. A full sprite renderer is the natural next step (the
  engine already exposes camera + entity/tile state to draw from).
* `AudioStreamer`, `Analytics`, `CloudSaveProvider`, and everything in `live/`
  ship as no-op/interface implementations so the app runs with no backend.
* `SecurityManager` signing hashes and `ContentApi` URLs are placeholders —
  see [SECURITY.md](SECURITY.md) and [BACKEND.md](BACKEND.md).
