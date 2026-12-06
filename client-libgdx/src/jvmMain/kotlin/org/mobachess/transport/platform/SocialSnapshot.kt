package org.mobachess.transport.platform

import com.badlogic.gdx.utils.JsonValue
import java.time.Instant

data class SocialFriend(val playerId: String, val username: String, val status: String)
data class FriendRequest(val id: String, val playerId: String, val username: String, val direction: String)
data class MatchInvite(
    val id: String, val playerId: String, val username: String, val direction: String,
    val status: String, val expiresAt: Instant
)
data class SocialSnapshot(
    val friends: List<SocialFriend>, val friendRequests: List<FriendRequest>, val matchInvites: List<MatchInvite>
)

internal fun parseSocialSnapshot(body: JsonValue): SocialSnapshot = SocialSnapshot(
    body.require("friends").map { SocialFriend(it.getString("player_id"), it.getString("username"), it.getString("status")) },
    body.require("friend_requests").map {
        FriendRequest(it.getString("id"), it.getString("player_id"), it.getString("username"), it.getString("direction"))
    },
    body.require("match_invites").map {
        MatchInvite(it.getString("id"), it.getString("player_id"), it.getString("username"),
            it.getString("direction"), it.getString("status"), Instant.parse(it.getString("expires_at")))
    }
)
