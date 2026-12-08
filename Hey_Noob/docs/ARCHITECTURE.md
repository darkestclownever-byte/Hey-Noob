# Architecture

Hey! Noob is split into a **native C engine** (all gameplay logic) and a **thin
Kotlin shell** (Android framework, UI, networking, storage). The boundary is a
single JNI bridge. This keeps the game deterministic and portable while using
Android only for what it's good at.

```
┌──────────────────────────── Android (Kotlin) ────────────────────────────┐
│  Activities / Fragments (UI)                                              │
│  ┌────────────┐  ┌──────────────┐  ┌───────────────┐  ┌────────────────┐  │
│  │ MainMenu   │  │ LevelSelect  │  │ DownloadScreen│  │ Settings/Stats │  │
│  └─────┬──────┘  └──────┬───────┘  └──────┬────────┘  └───────┬────────┘  │
│        │                │                 │                   │           │
│  ┌─────▼────────────────▼─────────────────▼───────────────────▼───────┐   │
│  │ GameEngine (facade)   SaveSystem   DownloadManager   SecurityMgr    │   │
│  └─────┬─────────────────────┬───────────────┬──────────────┬─────────┘   │
│        │ JNI                 │ EncryptedPrefs │ OkHttp/HTTPS  │ PackageMgr │
└────────┼─────────────────────┼───────────────┼──────────────┼────────────┘
         │                     │               │              │
┌────────▼─────────────────────┼───────────────┼──────────────┼────────────┐
│  Native C engine (libheynoob.so)             (your backend server)        │
│  hn_game  ─ state machine, run loop                                       │
│  hn_player ─ controller (jump/dash/coyote/buffer/hurt/respawn)            │
│  hn_physics/hn_collision ─ AABB solver, tile sweep                        │
│  hn_enemy/hn_trap ─ AI + trap phases, fake exits, hidden reveals          │
│  hn_level ─ JSON + binary load, RLE tiles, procedural generator           │
│  hn_save/hn_stats/hn_achievements ─ persistence + telemetry               │
│  hn_hash ─ SHA-256 (integrity), FNV-1a (keys)                             │
│  hn_alloc/hn_math/hn_str/hn_log/hn_timer/hn_camera/hn_input ─ core        │
└───────────────────────────────────────────────────────────────────────────┘
```

## Why native C for gameplay

* **Deterministic** — the simulation is identical across devices, which makes
  levels reproducible from a seed and makes daily challenges fair.
* **Fast + low-memory** — an arena allocator (`hn_alloc`) and packed structs
  keep per-frame allocation at zero and fit low-RAM devices.
* **Portable** — the engine has no Android dependency except through
  `hn_platform_android.*` and the JNI bridge, so it can be reused or unit-tested
  on desktop.

## The JNI boundary

`NativeBridge.kt` declares the `external` functions; `hn_jni.c` implements them.
The contract is intentionally tiny:

```
init/shutdown, setPaths
loadLevel(id) / loadLevelJson(id, json) / loadSeed(id, seed) / unload
pause / resume / restart
setInput(blob) / step(dt)          ← per frame
renderFormat/copyRender            ← framebuffer handoff to GLES
gameState / deaths / timeMs / levelId
achievement progress/unlock
lifetime stats (playtime/deaths/completions/jumps/dashes/fakeExits/hiddenTraps)
```

Input is marshalled once per frame into a compact binary blob
(`InputBlobby`) that mirrors the C `hn_input_state` struct, avoiding per-button
JNI calls.

## Frame loop

`GameSurfaceView` (GLES3) drives `RendererDelegate.onDrawFrame`, which:
1. asks the engine for its framebuffer format and copies pixels,
2. uploads them as a texture and draws a full-screen quad,
3. calls `GameEngine.tick()` → packs input → `nativeStep(dt)`.

`dt` is clamped to `[0.001, 0.05]`s so a stall never explodes the simulation;
the physics sub-steps when velocities are high to prevent tunneling.

## Data flow for a level

```
LevelSelect → GameActivity(levelId)
   → GameEngine.loadLevel(id)
       → LevelLoader.loadJson(id)        (downloaded pack ▸ bundled asset ▸ null)
       → NativeBridge.nativeLoadLevelJson(id, json)
           → hn_level_from_json()  (RLE tiles + entities)
               └ on parse failure → hn_level_generate(seed, difficulty)
       → finalize_level(): spawn entities, place player, reset camera+timer
```

## Persistence

* **Settings + progress**: `SaveSystem` (AndroidX Security `EncryptedSharedPreferences`,
  AES-256). JSON-serialized models (`PlayerProgress`, `GameSettings`).
* **Native save**: `hn_save` writes a versioned, CRC-tagged binary blob
  atomically (`.tmp` then rename) so a crash never corrupts a save.
* **Cloud-ready**: `CloudSaveProvider` interface with a default no-op; a real
  provider supplies push/pull + conflict resolution.

## Extensibility

New content (levels, packs, daily challenges) requires **no code changes** —
drop JSON in `assets/levels/` or serve a `.hnpack`. Monetization and live-ops
are all interface-first (`billing/`, `live/`, `save/cloud/`) so features slot in
without touching gameplay.
