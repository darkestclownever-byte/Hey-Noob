package com.ultrahacker.heynoob.engine

/**
 * Thin JNI bridge to the native C engine. All entry points are implemented in
 * `app/src/main/cpp/src/hn_jni.c`.
 *
 * The shared library is loaded once when this object is first touched.
 */
internal object NativeBridge {

    init {
        System.loadLibrary("heynoob")
    }

    external fun nativeInit(settingsJson: String)
    external fun nativeShutdown()
    external fun nativeLoadLevel(levelId: Int)
    external fun nativeLoadSeed(levelId: Int, seed: Long)
    external fun nativeLoadLevelJson(levelId: Int, json: String?)
    external fun nativeUnloadLevel()
    external fun nativePause()
    external fun nativeResume()
    external fun nativeGrantExtraLife(): Boolean
    external fun nativeExtraLivesRemaining(): Int
    external fun nativeRestart()
    external fun nativeStep(dt: Float)
    external fun nativeSetInput(blob: ByteArray)
    external fun nativeSetButtons(held: Int, px: Float, py: Float)
    external fun nativeSetButtons2(held: Int, pressed: Int)
    external fun nativeSetSensitivity(s: Float)
    external fun nativeSetArchetype(archetype: Int)
    external fun nativeValidateLevel(json: String?): Int
    external fun nativeTakeSoundEvents(): Int
    external fun nativeRenderFormat(out: IntArray): Int
    external fun nativeCopyRender(out: ByteArray): Int
    external fun nativeGameState(): Int
    external fun nativeDeaths(): Int
    external fun nativeLevelCoins(): Int
    external fun nativeLevelParTimeMs(): Int
    external fun nativeLevelTotalCoins(): Int
    external fun nativeSetSkin(skinId: Int)
    external fun nativeSetTheme(themeId: Int)
    external fun nativeSetHat(hatId: Int)
    external fun nativeSetTrail(trailId: Int)
    external fun nativeTimeMs(): Int
    external fun nativeLevelId(): Int
    external fun nativeAchievementProgress(id: String, value: Int): Int
    external fun nativeAchievementUnlock(id: String): Int
    external fun nativeTotalPlaytime(): Long
    external fun nativeTotalDeaths(): Long
    external fun nativeTotalCompletions(): Long
    external fun nativeTotalJumps(): Long
    external fun nativeTotalDashes(): Long
    external fun nativeFakeExits(): Long
    external fun nativeHiddenTraps(): Long
    external fun nativeSetPaths(app: String, cache: String, ext: String, tmp: String)
}