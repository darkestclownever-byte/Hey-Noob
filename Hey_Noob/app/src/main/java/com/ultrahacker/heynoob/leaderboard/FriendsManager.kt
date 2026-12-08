package com.ultrahacker.heynoob.leaderboard

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.ktx.functions
import com.google.firebase.ktx.Firebase
import com.ultrahacker.heynoob.logging.AppLogger
import kotlinx.coroutines.tasks.await

/**
 * Client-side half of the friends system (see functions/index.js "Friends /
 * social graph backend" section for the server half and the reasoning
 * behind why every mutation goes through a Cloud Function rather than a
 * direct Firestore write).
 *
 * Reads of the signed-in player's OWN friends/friendRequests subcollections
 * go straight to Firestore (firestore.rules allows that) since it's just a
 * display list with no anti-cheat concern. Anything that changes the graph,
 * or that needs to read across multiple other players' docs (the friends
 * leaderboard), goes through a callable function instead.
 */
class FriendsManager(
    private val context: Context,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val functions = Firebase.functions(FUNCTIONS_REGION)

    /** Returns the caller's friend code, generating one on first use. */
    suspend fun ensureFriendCode(): String? = runCatching {
        val result = functions.getHttpsCallable("ensureFriendCode").call().await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?>
        data?.get("code") as? String
    }.onFailure { AppLogger.e("ensureFriendCode failed", it) }.getOrNull()

    /** Sends a friend request to whoever owns [code]. Returns a
     *  human-readable error message on failure, or null on success. */
    suspend fun sendFriendRequest(code: String): String? {
        return try {
            functions.getHttpsCallable("sendFriendRequest")
                .call(mapOf("code" to code.trim().uppercase()))
                .await()
            null
        } catch (t: Throwable) {
            AppLogger.w("sendFriendRequest failed: ${t.message}")
            friendlyMessage(t)
        }
    }

    suspend fun respondToRequest(fromUid: String, accept: Boolean): Boolean = runCatching {
        functions.getHttpsCallable("respondFriendRequest")
            .call(mapOf("fromUid" to fromUid, "accept" to accept))
            .await()
        true
    }.onFailure { AppLogger.e("respondFriendRequest failed", it) }.getOrDefault(false)

    suspend fun removeFriend(friendUid: String): Boolean = runCatching {
        functions.getHttpsCallable("removeFriend").call(mapOf("friendUid" to friendUid)).await()
        true
    }.onFailure { AppLogger.e("removeFriend failed", it) }.getOrDefault(false)

    suspend fun fetchFriendsList(): List<Friend> = runCatching {
        val myUid = auth.currentUser?.uid ?: return emptyList()
        db.collection("users").document(myUid).collection("friends").get().await()
            .documents.map { d -> Friend(uid = d.id, displayName = d.getString("displayName") ?: "Noob") }
    }.onFailure { AppLogger.e("fetchFriendsList failed", it) }.getOrDefault(emptyList())

    suspend fun fetchPendingRequests(): List<FriendRequest> = runCatching {
        val myUid = auth.currentUser?.uid ?: return emptyList()
        db.collection("users").document(myUid).collection("friendRequests").get().await()
            .documents.map { d ->
                FriendRequest(fromUid = d.id, fromDisplayName = d.getString("fromDisplayName") ?: "Noob")
            }
    }.onFailure { AppLogger.e("fetchPendingRequests failed", it) }.getOrDefault(emptyList())

    /**
     * Fetches the friends board (caller + friends, ranked by furthest
     * level) and attaches [LeaderboardEntry.rankDelta] by comparing against
     * the ranking saved from the last call on this device -- then updates
     * that saved ranking for next time. First-ever call (or a
     * newly-added friend) reports null delta rather than a misleading 0.
     */
    suspend fun fetchFriendsLeaderboard(): List<LeaderboardEntry> = runCatching {
        val result = functions.getHttpsCallable("getFriendsLeaderboard").call().await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val rawEntries = data?.get("entries") as? List<Map<String, Any?>> ?: emptyList()

        val entries = rawEntries.map { e ->
            LeaderboardEntry(
                uid = e["uid"] as? String ?: "",
                displayName = e["displayName"] as? String ?: "Noob",
                value = (e["furthestLevel"] as? Number)?.toLong() ?: 0L,
                secondary = (e["totalCoins"] as? Number)?.toLong() ?: 0L
            )
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val withDelta = entries.mapIndexed { index, entry ->
            val previousRank = if (prefs.contains(entry.uid)) prefs.getInt(entry.uid, -1) else -1
            val delta = if (previousRank >= 0) previousRank - index else null
            entry.copy(rankDelta = delta)
        }

        prefs.edit().apply {
            clear()
            withDelta.forEachIndexed { index, entry -> putInt(entry.uid, index) }
        }.apply()

        withDelta
    }.onFailure { AppLogger.e("fetchFriendsLeaderboard failed", it) }.getOrDefault(emptyList())

    private fun friendlyMessage(t: Throwable): String = when {
        t.message?.contains("not-found", ignoreCase = true) == true -> "No player found with that code."
        t.message?.contains("already-exists", ignoreCase = true) == true -> "You're already friends."
        t.message?.contains("invalid-argument", ignoreCase = true) == true -> "That code doesn't look right."
        else -> "Couldn't send that request. Try again."
    }

    companion object {
        // Must match LB_REGION / FRIENDS_REGION in functions/index.js.
        private const val FUNCTIONS_REGION = "asia-south1"
        private const val PREFS_NAME = "friends_leaderboard_ranks"
    }
}
