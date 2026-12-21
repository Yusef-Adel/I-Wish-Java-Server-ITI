package iti.iwish.server.features.chat.data;

import iti.iwish.server.features.chat.model.Conversation;
import iti.iwish.server.features.chat.model.ConversationKind;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Conversations and their members.
 * DIRECT: one per pair, stored once as (smaller id, bigger id). SECRET: one per wish item.
 */
public class ConversationRepository {

    /** What the service needs to authorize a member. DIRECT has the pair; SECRET has the wish item. */
    public record Membership(long conversationId, ConversationKind kind, Long userLowId, Long userHighId,
                             Long wishItemId) {

        /** In a direct chat between 3 and 7, otherUserId(3) is 7. */
        public long otherUserId(long userId) {
            return userLowId == userId ? userHighId : userLowId;
        }
    }

    private static final String DIRECT_ROWS = """
            SELECT c.id, c.kind, NULL AS wish_item_id, u.id AS friend_id, u.username, u.display_name
            FROM conversation_members m
            JOIN conversations c ON c.id = m.conversation_id AND c.kind = 'DIRECT'
            JOIN friendships f ON f.user_low_id = c.user_low_id AND f.user_high_id = c.user_high_id
                 AND f.status = 'ACCEPTED'
            JOIN users u ON u.id = IF(c.user_low_id = ?, c.user_high_id, c.user_low_id)
            WHERE m.user_id = ? AND c.id > ?
            """;

    private static final String SECRET_ROWS = """
            SELECT c.id, c.kind, c.wish_item_id, NULL AS friend_id, NULL AS username, NULL AS display_name
            FROM conversation_members m
            JOIN conversations c ON c.id = m.conversation_id AND c.kind = 'SECRET'
            JOIN wish_items wi ON wi.id = c.wish_item_id AND wi.status IN ('ACTIVE', 'FUNDED')
            JOIN wishlists wl ON wl.id = wi.wishlist_id AND wl.status = 'ACTIVE' AND wl.owner_id <> ?
            JOIN friendships f ON f.user_low_id = LEAST(?, wl.owner_id) AND f.user_high_id = GREATEST(?, wl.owner_id)
                 AND f.status = 'ACCEPTED'
            WHERE m.user_id = ? AND c.id > ?
            """;

    public Optional<Long> findDirectId(Connection db, long userA, long userB) throws SQLException {
        return Sql.findOne(db,
                "SELECT id FROM conversations WHERE kind='DIRECT' AND user_low_id=? AND user_high_id=?",
                row -> row.getLong("id"), Math.min(userA, userB), Math.max(userA, userB));
    }

    public Optional<Long> findSecretId(Connection db, long wishItemId) throws SQLException {
        return Sql.findOne(db, "SELECT id FROM conversations WHERE kind='SECRET' AND wish_item_id=?",
                row -> row.getLong("id"), wishItemId);
    }

    /** Inserts the conversation and both members. Run it inside one transaction. */
    public long createDirect(Connection db, long userA, long userB) throws SQLException {
        long conversationId = Sql.insert(db,
                "INSERT INTO conversations(kind, user_low_id, user_high_id) VALUES ('DIRECT', ?, ?)",
                Math.min(userA, userB), Math.max(userA, userB));
        addMember(db, conversationId, userA);
        addMember(db, conversationId, userB);
        return conversationId;
    }

    /** Inserts the item's conversation with its first member. Run it inside one transaction. */
    public long createSecret(Connection db, long wishItemId, long firstMemberId) throws SQLException {
        long conversationId = Sql.insert(db,
                "INSERT INTO conversations(kind, wish_item_id) VALUES ('SECRET', ?)", wishItemId);
        addMember(db, conversationId, firstMemberId);
        return conversationId;
    }

    public void addMember(Connection db, long conversationId, long userId) throws SQLException {
        Sql.update(db, "INSERT INTO conversation_members(conversation_id, user_id) VALUES (?, ?)",
                conversationId, userId);
    }

    /**
     * Adds the member, or does nothing if they already are one. Safe when the same user joins twice
     * at the same moment: the second insert finds the row and changes nothing instead of failing.
     */
    public void addMemberIfMissing(Connection db, long conversationId, long userId) throws SQLException {
        Sql.update(db, """
                INSERT INTO conversation_members(conversation_id, user_id) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE user_id = user_id
                """, conversationId, userId);
    }

    /** Empty when the user is not a member (the service answers 404). */
    public Optional<Membership> findMembership(Connection db, long conversationId, long userId) throws SQLException {
        return Sql.findOne(db, """
                SELECT c.id, c.kind, c.user_low_id, c.user_high_id, c.wish_item_id
                FROM conversations c JOIN conversation_members m ON m.conversation_id = c.id
                WHERE c.id=? AND m.user_id=?
                """, ConversationRepository::toMembership, conversationId, userId);
    }

    /**
     * The user's conversations they can still use, by ascending id: DIRECT with an accepted friend,
     * SECRET on an open item whose owner is still their friend.
     */
    public List<Conversation> listVisible(Connection db, long userId, long afterId, int fetch) throws SQLException {
        return Sql.findAll(db, "(" + DIRECT_ROWS + ") UNION ALL (" + SECRET_ROWS + ") ORDER BY id LIMIT ?",
                ConversationRepository::toConversation,
                userId, userId, afterId,
                userId, userId, userId, userId, afterId,
                fetch);
    }

    private static Membership toMembership(ResultSet row) throws SQLException {
        return new Membership(
                row.getLong("id"),
                ConversationKind.valueOf(row.getString("kind")),
                ChatRows.nullableLong(row, "user_low_id"),
                ChatRows.nullableLong(row, "user_high_id"),
                ChatRows.nullableLong(row, "wish_item_id"));
    }

    private static Conversation toConversation(ResultSet row) throws SQLException {
        String id = Long.toString(row.getLong("id"));
        return switch (ConversationKind.valueOf(row.getString("kind"))) {
            case DIRECT -> Conversation.direct(id, ChatRows.toUser(row, "friend_id"));
            case SECRET -> Conversation.secret(id, Long.toString(row.getLong("wish_item_id")));
        };
    }
}
