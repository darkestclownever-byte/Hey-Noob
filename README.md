# Hey! Noob

A 2D puzzle-platformer that lies to you. Handcrafted-style levels full of
hidden traps, fake exits and surprise mechanics — inspired by the *feel* of
trial-and-death platformers, but with **entirely original** characters,
artwork, animation, audio, story and level design. No copyrighted assets from
any existing game are used anywhere in this project.

* **Package:** `com.ultrahacker.heynoob`
* **Engine:** native **C** (NDK) for physics, collision, AI, traps, level
  loading, save, stats — with a thin Kotlin layer for Android framework APIs.
* **Content:** 500+ bundled levels, plus downloadable level packs from your own
  server with integrity + license verification.

---

## Feature checklist

| Area | Status |
|------|--------|
| Native C engine (physics, collision, AI, traps, save, stats) | ✅ |
| 500+ handcrafted-style levels, increasing difficulty | ✅ (`assets/levels/`) |
| Hidden traps, fake exits, surprise mechanics, checkpoints | ✅ |
| Death counter, timer, smooth controls, 60 FPS loop | ✅ |
| Pause / restart / settings / sound + music controls | ✅ |
| Unity Ads + AdMob through LevelPlay (rewarded, interstitial, main-menu banner) | ✅ (requires Unity/LevelPlay and AdMob dashboard setup; see `docs/ADS_SETUP.md`) |
| Achievement system + progress saving (encrypted) | ✅ |
| JSON + binary level formats, DLC / daily-challenge ready | ✅ |
| Remote download: version check, resume, progress/speed/ETA, retry, SHA-256, auto-extract | ✅ |
| Security: signature validation, HTTPS, server-side license, integrity gating | ✅ |
| Modern animated UI (splash, menu, settings, level select, download, pause, game over, victory, achievements, stats) | ✅ |
| Future hooks: Play Billing, IAP, coins, skins, remove-ads, VIP, cloud save, leaderboards, daily rewards, events, battle pass | ✅ (interfaces) |
| Unit-test-friendly structure + sample tests | ✅ |

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the full design.

---

## Project layout

```
app/
  src/main/
    cpp/                  native C engine (NDK)
      include/            public headers (hn_*.h)
      src/                implementation (hn_*.c) + JNI bridge
      CMakeLists.txt
    java/com/ultrahacker/heynoob/
      engine/             JNI bridge, GLES renderer, surface, input packing
      ui/                 activities + fragments (menu, settings, levels, ...)
      download/           download manager + foreground service + extractor
      network/            OkHttp content API, license client, models
      security/           signature validation, integrity checks, license
      save/               encrypted save system + cloud-ready models
      audio/              music + sfx manager, cache, streaming
      achievements/       catalog
      billing/            Google Play Billing façade (future-ready)
      analytics/          pluggable analytics (no-op default)
      live/               leaderboards, daily rewards, battle pass hooks
      content/            level catalog + loader
    res/                  layouts, drawables, themes, animations
    assets/
      levels/             500 JSON levels + index.json
      art/                original sprites, tiles, background
      audio/              synthesized WAV music + sfx
scripts/
  generate_levels.py      regenerate the 500 levels
  generate_assets.py      regenerate all art + audio (original)
  pack_levels.py          build downloadable .hnpack archives + manifest
docs/
  ARCHITECTURE.md  BUILD.md  SECURITY.md  LEVEL_FORMAT.md  BACKEND.md
```

---

## Quick start

1. Open the project in **Android Studio** (Giraffe+), or install the Android
   SDK + NDK 26 and CMake 3.22.
2. Copy `local.properties.template` → `local.properties` and set your SDK/NDK
   paths.
3. Build & run:
   ```
   ./gradlew :app:assembleDebug
   ```
   Android Studio provisions the Gradle wrapper JAR automatically; if you build
   from the CLI first, run `gradle wrapper` once (see [docs/BUILD.md](docs/BUILD.md)).

Regenerate content any time:
```
python3 scripts/generate_levels.py --count 500
python3 scripts/generate_assets.py
python3 scripts/pack_levels.py
```

---

## Originality & licensing

Every asset in this repository is generated programmatically by the scripts in
`scripts/` — geometric sprites, gradient backgrounds and synthesized audio. None
of it is copied or derived from any existing commercial game. The gameplay
*genre* (die-and-retry platforming) is not copyrightable; the specific
characters, art, audio, story, names and level layouts here are original to this
project.

You own the code you generate here. Before shipping, replace the placeholder
signing hashes in `SecurityManager` and the example server URLs with your own.
