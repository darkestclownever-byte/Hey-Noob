package com.ultrahacker.heynoob.leaderboard

/** One accepted friend, as stored under users/{uid}/friends/{friendUid}. */
data class Friend(
    val uid: String,
    val displayName: String
)

/** One incoming, not-yet-accepted friend request. */
data class FriendRequest(
    val fromUid: String,
    val fromDisplayName: String
)
