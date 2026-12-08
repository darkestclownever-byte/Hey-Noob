package com.ultrahacker.heynoob.leaderboard

/**
 * One row on a leaderboard. [value] means different things depending on
 * which board it came from -- furthest level (global/friends), best time in
 * ms (fastest completion), or best death count (lowest deaths) -- callers
 * format it appropriately for the board they requested.
 *
 * [rankDelta] is only populated on the Friends board: how many positions
 * this player has moved up (positive) or down (negative) since the last
 * time this device checked the friends board. Null means "no previous
 * reading to compare against" (first time ever viewing, or a friend who
 * just joined) -- callers should hide the indicator rather than show 0.
 */
data class LeaderboardEntry(
    val uid: String,
    val displayName: String,
    val value: Long,
    val secondary: Long = 0L,
    val rankDelta: Int? = null
)
