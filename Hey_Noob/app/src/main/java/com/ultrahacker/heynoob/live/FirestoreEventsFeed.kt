package com.ultrahacker.heynoob.live

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.ultrahacker.heynoob.logging.AppLogger
import kotlinx.coroutines.tasks.await

/**
 * Reads seasonal / limited-time events straight from Firestore -- same
 * "client reads, never writes" pattern as LeaderboardManager, except events
 * have no anti-cheat concern (they're admin-authored via the Firebase
 * Console, not player-submitted), so there's no Cloud Function needed on
 * this side, only a security rule that blocks client writes (see
 * firestore.rules).
 *
 * Document shape expected under the `events` collection, one doc per event,
 * doc id == GameEvent.id:
 *   title: string
 *   description: string (optional)
 *   startMs: number (ms since epoch)
 *   endMs: number (ms since epoch)
 *   kind: string ("seasonal" | "limited_time_reward" | ...)
 *   rewardCoins: number (optional, default 0)
 *   rewardSkinId: string (optional)
 *   rewardThemeId: string (optional)
 *
 * To publish an event: add a doc to Firestore's `events` collection with
 * the fields above. No app update or Cloud Function deploy needed -- the
 * same "config data, not code" approach as ChallengeCatalog and Remote
 * Config elsewhere in this project.
 */
class FirestoreEventsFeed(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) : EventsFeed {

    /** Returns events whose [start, end) window contains "now", newest
     * start first. Requires no sign-in -- events are public, unlike
     * leaderboards/friends, so this doesn't gate on auth.currentUser. */
    override suspend fun activeEvents(): List<GameEvent> = runCatching {
        val now = System.currentTimeMillis()
        db.collection("events")
            .whereLessThanOrEqualTo("startMs", now)
            .orderBy("startMs", Query.Direction.DESCENDING)
            .get()
            .await()
            .documents
            .mapNotNull { d ->
                val endMs = d.getLong("endMs") ?: return@mapNotNull null
                if (endMs <= now) return@mapNotNull null // already ended, skip
                GameEvent(
                    id = d.id,
                    title = d.getString("title") ?: return@mapNotNull null,
                    startMs = d.getLong("startMs") ?: return@mapNotNull null,
                    endMs = endMs,
                    kind = d.getString("kind") ?: "seasonal",
                    description = d.getString("description") ?: "",
                    rewardCoins = (d.getLong("rewardCoins") ?: 0L).toInt(),
                    rewardSkinId = d.getString("rewardSkinId"),
                    rewardThemeId = d.getString("rewardThemeId")
                )
            }
    }.onFailure {
        AppLogger.e("Events fetch failed", it)
    }.getOrDefault(emptyList())
}
