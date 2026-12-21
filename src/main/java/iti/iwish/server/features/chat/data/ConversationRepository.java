package iti.iwish.server.features.chat.data;

import iti.iwish.server.features.chat.model.Conversation;
import iti.iwish.server.features.chat.model.ConversationKind;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Conversations and their members. A direct pair is stored once as (smaller id, bigger id). */
public class ConversationRepository {

    /** What the service needs to authorize a member. The user ids are null for SECRET conversations. */
    public record Membership(long conversationId, ConversationKind kind, Long userLowId, Long userHighId) {

        /** In a direct chat between 3 and 7, otherUserId(3) is 7. */
        public long otherUserId(long userId) {
            return userLowId == userId ? userHighId : userLowId;
        }
    }

    public Optional<Long> findDirectId(Connection db, long userA, long userB) throws SQLException {
        return Sql.findOne(db,
                "SELECT id FROM conversations WHERE kind='DIRECT' AND user_low_id=? AND user_high_id=?",
                row -> row.getLong("id"), Math.min(userA, userB), Math.max(userA, userB));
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

    public void addMember(Connection db, long conversationId, long userId) throws SQLException {
        Sql.update(db, "INSERT INTO conversation_members(conversation_id, user_id) VALUES (?, ?)",
                conversationId, userId);
    }

    /** Empty when the user is not a member (the service answers 404). */
    public Optional<Membership> findMembership(Connection db, long conversationId, long userId) throws SQLException {
        return Sql.findOne(db, """
                SELECT c.id, c.kind, c.user_low_id, c.user_high_id
                FROM conversations c JOIN conversation_members m ON m.conversation_id = c.id
                WHERE c.id=? AND m.user_id=?
                """, ConversationRepository::toMembership, conversationId, userId);
    }

    /** The user's direct conversations whose friendship is still ACCEPTED, by ascending id. */
    public List<Conversation> listDirect(Connection db, long userId, long afterId, int fetch) throws SQLException {
        return Sql.findAll(db, """
                SELECT c.id, u.id AS friend_id, u.username, u.display_name
                FROM conversation_members m
                JOIN conversations c ON c.id = m.conversation_id AND c.kind = 'DIRECT'
                JOIN friendships f ON f.user_low_id = c.user_low_id AND f.user_high_id = c.user_high_id
                     AND f.status = 'ACCEPTED'
                JOIN users u ON u.id = IF(c.user_low_id = ?, c.user_high_id, c.user_low_id)
                WHERE m.user_id = ? AND c.id > ?
                ORDER BY c.id
                LIMIT ?
                """, row -> Conversation.direct(Long.toString(row.getLong("id")), ChatRows.toUser(row, "friend_id")),
                userId, userId, afterId, fetch);
    }

    private static Membership toMembership(ResultSet row) throws SQLException {
        return new Membership(
                row.getLong("id"),
                ConversationKind.valueOf(row.getString("kind")),
                ChatRows.nullableLong(row, "user_low_id"),
                ChatRows.nullableLong(row, "user_high_id"));
    }
}
