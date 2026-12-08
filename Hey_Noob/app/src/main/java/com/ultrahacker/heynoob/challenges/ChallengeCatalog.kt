package com.ultrahacker.heynoob.challenges

import kotlin.random.Random

enum class ChallengeType { COINS, LEVELS, NO_DEATH_CLEAR, NO_CHECKPOINT_CLEAR, BOSS_CLEAR }

data class ChallengeDef(
    val type: ChallengeType,
    val target: Int,
    val rewardCoins: Int,
    val description: String
)

/**
 * Challenge definitions are deterministic, not authored or stored anywhere
 * -- every player gets the identical daily challenge (and the identical
 * weekly challenge) automatically, derived purely from today's date / this
 * week's number. No backend, admin panel, or Cloud Function is needed to
 * "publish" a new challenge each day; it just falls out of the date, the
 * same way level generation falls out of a seed.
 *
 * Progress toward these lives in PlayerProgress (see SaveSystem's
 * onCoinCollected/onLevelCleared/bumpChallenge), which already syncs
 * through the existing Cloud Save mirror -- no new Firestore collection or
 * rules needed for this feature.
 */
object ChallengeCatalog {

    fun dailyFor(dayKey: Long): ChallengeDef {
        val rng = Random(dayKey * 0x2545F4914F6CDD1DL)
        return when (rng.nextInt(4)) {
            0 -> {
                val n = 30 + rng.nextInt(50)
                ChallengeDef(ChallengeType.COINS, n, 80, "Collect $n coins today")
            }
            1 -> {
                val n = 2 + rng.nextInt(4)
                ChallengeDef(ChallengeType.LEVELS, n, 100, "Clear $n levels today")
            }
            2 -> ChallengeDef(ChallengeType.NO_DEATH_CLEAR, 1, 60, "Clear a level without dying")
            else -> ChallengeDef(ChallengeType.NO_CHECKPOINT_CLEAR, 1, 60, "Clear a level without touching a checkpoint")
        }
    }

    fun weeklyFor(weekKey: Long): ChallengeDef {
        val rng = Random(weekKey * -0x61c8864680b583ebL) // 0x9E3779B97F4A7C15 as signed
        return when (rng.nextInt(4)) {
            0 -> {
                val n = 300 + rng.nextInt(300)
                ChallengeDef(ChallengeType.COINS, n, 400, "Collect $n coins this week")
            }
            1 -> {
                val n = 15 + rng.nextInt(16)
                ChallengeDef(ChallengeType.LEVELS, n, 500, "Clear $n levels this week")
            }
            2 -> ChallengeDef(ChallengeType.BOSS_CLEAR, 1, 350, "Clear a Boss Challenge level this week")
            else -> {
                val n = 3 + rng.nextInt(3)
                ChallengeDef(ChallengeType.NO_DEATH_CLEAR, n, 450, "Clear $n levels without dying this week")
            }
        }
    }
}
