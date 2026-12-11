# Building Hey! Noob

## Prerequisites

* **Android Studio** Giraffe (2023.3) or newer, **or** command-line SDK tools.
* **Android SDK** platform 34 (compile/target), min SDK 21.
* **NDK** 26.1.10909125 (or compatible r26).
* **CMake** 3.22.1.
* **JDK 17**.

The Android SDK on this machine is at:
```
C:\Users\karti\AppData\Local\Android\Sdk
```

## One-time setup

1. Copy the template and adjust paths if needed:
   ```
   copy local.properties.template local.properties
   ```
   `local.properties` (never committed) should contain:
   ```
   sdk.dir=C\:\\Users\\karti\\AppData\\Local\\Android\\Sdk
   ```
   The NDK + CMake are resolved automatically by AGP from the versions pinned in
   `app/build.gradle.kts` and `gradle.properties`. Install them via:
   ```
   sdkmanager "ndk;26.1.10909125" "cmake;3.22.1"
   ```

2. **Gradle wrapper JAR.** This repo ships `gradlew`, `gradlew.bat` and
   `gradle/wrapper/gradle-wrapper.properties`. The binary
   `gradle-wrapper.jar` is intentionally not committed. Provision it once:
   * Open the project in Android Studio (it does this automatically), **or**
   * With a system Gradle installed: `gradle wrapper --gradle-version 8.7`.

## Build

```
./gradlew :app:assembleDebug          # debug APK
./gradlew :app:assembleRelease        # release (needs signing config)
./gradlew :app:bundleRelease          # AAB for Play
```

Outputs land in `app/build/outputs/`.

## Native build

The C engine builds automatically as part of the Gradle build via
`externalNativeBuild` → `app/src/main/cpp/CMakeLists.txt`, producing
`libheynoob.so` for `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`.

To iterate on the engine alone you can compile the pure-C core on a desktop
(no Android needed) for fast unit testing:
```
cd app/src/main/cpp
gcc -std=c11 -D_POSIX_C_SOURCE=200809L -Iinclude -c src/hn_*.c
```
(Exclude `hn_jni.c` off-device — it needs the NDK's `jni.h`.)

## Signing (release)

No signing key or password is stored in the repository. Debug builds use the
standard Android debug key. To sign a release build, provide all of these
values through the environment (or equivalent Gradle project properties):

```
RELEASE_STORE_FILE=/path/to/upload.jks
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=upload
RELEASE_KEY_PASSWORD=...
```

If these values are absent, the release artifact is unsigned and is not ready
for Play upload. After configuring the production key, compute its certificate
SHA-256 and set the expected production hash in `SecurityManager` using a
secure build-time configuration (see [SECURITY.md](SECURITY.md)).

## Regenerating content

```
python3 scripts/generate_levels.py --count 500   # → assets/levels/
python3 scripts/generate_assets.py               # → assets/art, assets/audio
python3 scripts/pack_levels.py                   # → dist/packs/*.hnpack + manifest.json
```

## Unit tests

```
./gradlew :app:testDebugUnitTest
```
Sample tests live in `app/src/test/…` (`DownloadProgressTest`,
`LevelCatalogTest`).

## Tests / CI notes

* Keep `gradle-wrapper.jar` out of version control; CI should run
  `gradle wrapper` or use `actions/setup-gradle`.
* The native build requires the NDK on CI runners
  (`sdkmanager "ndk;26.1.10909125"`).
