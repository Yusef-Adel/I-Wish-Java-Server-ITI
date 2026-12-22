package iti.iwish.server.features.chat.data;

import iti.iwish.server.features.chat.model.Message;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Saved chat messages with their sender. Messages are never edited or deleted. */
public class MessageRepository {

    private static final String SELECT_MESSAGE = """
            SELECT m.id, m.conversation_id, m.body, m.created_at,
                   u.id AS sender_id, u.username, u.display_name
            FROM messages m JOIN users u ON u.id = m.sender_id
            """;

    /** Messages after afterId, ascending. Pass fetch = limit + 1 so Page can tell if more exist. */
    public List<Message> list(Connection db, long conversationId, long afterId, int fetch) throws SQLException {
        return Sql.findAll(db, SELECT_MESSAGE + " WHERE m.conversation_id=? AND m.id>? ORDER BY m.id LIMIT ?",
                ChatRows::toMessage, conversationId, afterId, fetch);
    }

    public Optional<Message> findById(Connection db, long conversationId, long messageId) throws SQLException {
        return Sql.findOne(db, SELECT_MESSAGE + " WHERE m.conversation_id=? AND m.id=?",
                ChatRows::toMessage, conversationId, messageId);
    }

    /** The message a sender already saved with this clientMessageId, used to answer retries. */
    public Optional<Message> findByClientId(Connection db, long conversationId, long senderId, String clientMessageId)
            throws SQLException {
        return Sql.findOne(db,
                SELECT_MESSAGE + " WHERE m.conversation_id=? AND m.sender_id=? AND m.client_message_id=?",
                ChatRows::toMessage, conversationId, senderId, clientMessageId);
    }

    /**
     * Saves a message. Clients poll with "messages after the last ID I have", so within one conversation IDs
     * must become visible in order. The conversation row is locked first: the next sender gets its ID only
     * after this transaction commits, and a poll can never skip a message that was still being saved.
     */
    public long insert(Connection db, long conversationId, long senderId, String clientMessageId, String body)
            throws SQLException {
        Sql.findOne(db, "SELECT id FROM conversations WHERE id=? FOR UPDATE", row -> row.getLong("id"), conversationId);
        return Sql.insert(db,
                "INSERT INTO messages(conversation_id, sender_id, client_message_id, body) VALUES (?, ?, ?, ?)",
                conversationId, senderId, clientMessageId, body);
    }
}
