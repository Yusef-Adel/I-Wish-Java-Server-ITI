package iti.iwish.server.features.chat.data;

import iti.iwish.server.features.chat.model.ChatUser;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Each member's newest read message (conversation_members.last_read_message_id, migration 002). */
public class ReadReceiptRepository {

    /** One member and whether they have read a given message. */
    public record MemberReadState(ChatUser member, boolean seen) {}

    /** Moves the member's read point forward only; an older id changes nothing. */
    public void markRead(Connection db, long conversationId, long userId, long messageId) throws SQLException {
        Sql.update(db, """
                UPDATE conversation_members SET last_read_message_id=?
                WHERE conversation_id=? AND user_id=?
                  AND (last_read_message_id IS NULL OR last_read_message_id < ?)
                """, messageId, conversationId, userId, messageId);
    }

    /** Every member except the sender, with seen = their read point reached the message. */
    public List<MemberReadState> listOtherMembers(Connection db, long conversationId, long senderId, long messageId)
            throws SQLException {
        return Sql.findAll(db, """
                SELECT u.id, u.username, u.display_name,
                       COALESCE(m.last_read_message_id >= ?, FALSE) AS seen
                FROM conversation_members m JOIN users u ON u.id = m.user_id
                WHERE m.conversation_id=? AND m.user_id<>?
                ORDER BY u.display_name, u.id
                """, row -> new MemberReadState(ChatRows.toUser(row, "id"), row.getBoolean("seen")),
                messageId, conversationId, senderId);
    }
}
