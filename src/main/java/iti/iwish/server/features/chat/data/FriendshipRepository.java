package iti.iwish.server.features.chat.data;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Temporary: only the friendship check chat needs, until the team shares one friendships repository.
 * Rows are stored once per pair as (smaller id, bigger id), so callers pass the two users in any order.
 */
public class FriendshipRepository {

    private static final String STATUS_QUERY = "SELECT status FROM friendships WHERE user_low_id=? AND user_high_id=?";

    /** With lock=true the row is read FOR SHARE, so a concurrent unfriend waits for the chat write. */
    public boolean isAcceptedFriend(Connection db, long userA, long userB, boolean lock) throws SQLException {
        String sql = lock ? STATUS_QUERY + " FOR SHARE" : STATUS_QUERY;
        return Sql.findOne(db, sql, row -> row.getString("status"), Math.min(userA, userB), Math.max(userA, userB))
                .map("ACCEPTED"::equals)
                .orElse(false);
    }
}
