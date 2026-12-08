package com.ultrahacker.heynoob.leaderboard

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.functions.ktx.functions
import com.google.firebase.ktx.Firebase
import com.ultrahacker.heynoob.logging.AppLogger
import kotlinx.coroutines.tasks.await

/**
 * Reads leaderboard standings straight from Firestore.
 *
 * Writes go through Cloud Functions instead of writing to Firestore directly.
 */
class LeaderboardManager(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {

    private val functions = Firebase.functions(FUNCTIONS_REGION)

    suspend fun submitGlobal(furthestLevel: Int, totalCoins: Int) {
        if (auth.currentUser == null) return

        runCatching {
            functions.getHttpsCallable("submitGlobalScore")
                .call(
                    mapOf(
                        "furthestLevel" to furthestLevel,
                        "totalCoins" to totalCoins
                    )
                )
                .await()
        }.onFailure {
            AppLogger.e("Leaderboard global submit failed", it)
        }
    }

    suspend fun submitLevelScore(
        levelId: Int,
        timeMs: Long,
        deaths: Int
    ) {
        if (auth.currentUser == null) return

        runCatching {
            functions.getHttpsCallable("submitLevelScore")
                .call(
                    mapOf(
                        "levelId" to levelId,
                        "timeMs" to timeMs,
                        "deaths" to deaths
                    )
                )
                .await()
        }.onFailure {
            AppLogger.e("Leaderboard level submit failed", it)
        }
    }

    suspend fun fetchGlobal(
        limit: Long = 50
    ): List<LeaderboardEntry> = runCatching {

        db.collection("leaderboards")
            .document("global")
            .collection("scores")
            .orderBy(
                "furthestLevel",
                Query.Direction.DESCENDING
            )
            .limit(limit)
            .get()
            .await()
            .documents
            .map { d ->
                LeaderboardEntry(
                    uid = d.id,
                    displayName = d.getString("displayName") ?: "Noob",
                    value = d.getLong("furthestLevel") ?: 0L,
                    secondary = d.getLong("totalCoins") ?: 0L
                )
            }

    }.onFailure {
        AppLogger.e("Leaderboard global fetch failed", it)
    }.getOrDefault(emptyList())

    suspend fun fetchLevelFastest(
        levelId: Int,
        limit: Long = 50
    ): List<LeaderboardEntry> =
        fetchLevelBoard(levelId, "bestTimeMs", limit)

    suspend fun fetchLevelLowestDeaths(
        levelId: Int,
        limit: Long = 50
    ): List<LeaderboardEntry> =
        fetchLevelBoard(levelId, "bestDeaths", limit)

    private suspend fun fetchLevelBoard(
        levelId: Int,
        field: String,
        limit: Long
    ): List<LeaderboardEntry> = runCatching {

        db.collection("leaderboards")
            .document("level_$levelId")
            .collection("scores")
            .orderBy(
                field,
                Query.Direction.ASCENDING
            )
            .limit(limit)
            .get()
            .await()
            .documents
            .map { d ->
                LeaderboardEntry(
                    uid = d.id,
                    displayName = d.getString("displayName") ?: "Noob",
                    value = d.getLong(field) ?: 0L
                )
            }

    }.onFailure {
        AppLogger.e("Leaderboard level fetch failed", it)
    }.getOrDefault(emptyList())

    companion object {
        private const val FUNCTIONS_REGION = "asia-south1"
    }
}