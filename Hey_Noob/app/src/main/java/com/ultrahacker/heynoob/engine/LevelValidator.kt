package com.ultrahacker.heynoob.engine

/**
 * Level Lab validator facade.
 *
 * Community levels must satisfy the Troll Design Bible's "be-fair" guarantee:
 * a real exit that a surviving player can actually reach. This runs the native
 * grid-BFS solver ([NativeBridge.nativeValidateLevel]) over a level's JSON and
 * turns the result into a pass/fail plus a human-readable reason.
 *
 * Use before accepting a submitted / edited level:
 *   val v = LevelValidator.validate(json)
 *   if (!v.ok) showError(v.reason)
 */
object LevelValidator {

    /** Mirrors native `hn_validate_result`. */
    enum class Result(val code: Int, val ok: Boolean, val reason: String) {
        OK(0, true, "Solvable — the exit is reachable."),
        NO_SPAWN(1, false, "No player spawn."),
        NO_EXIT(2, false, "No real exit."),
        SPAWN_BLOCKED(3, false, "Spawn is inside a wall."),
        EXIT_UNREACHABLE(4, false, "Exit can't be reached — soft-lock."),
        TOO_BIG(5, false, "Level exceeds validator size limits."),
        UNKNOWN(-1, false, "Unknown validation error.");

        companion object {
            fun of(code: Int) = entries.firstOrNull { it.code == code } ?: UNKNOWN
        }
    }

    fun validate(json: String?): Result {
        if (json.isNullOrBlank()) return Result.NO_EXIT
        val code = runCatching { NativeBridge.nativeValidateLevel(json) }.getOrDefault(-1)
        return Result.of(code)
    }
}
