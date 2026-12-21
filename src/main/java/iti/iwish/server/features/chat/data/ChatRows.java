package iti.iwish.server.features.chat.data;

import iti.iwish.server.features.chat.model.ChatUser;
import iti.iwish.server.features.chat.model.Message;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Turns result rows into chat models. Shared by all chat repositories so the mapping lives in one place. */
final class ChatRows {

    private ChatRows() {}

    static ChatUser toUser(ResultSet row, String idColumn) throws SQLException {
        return new ChatUser(idText(row, idColumn), row.getString("username"), row.getString("display_name"));
    }

    static Message toMessage(ResultSet row) throws SQLException {
        return new Message(
                idText(row, "id"),
                idText(row, "conversation_id"),
                toUser(row, "sender_id"),
                row.getString("body"),
                row.getTimestamp("created_at").toInstant().toString());
    }

    static Long nullableLong(ResultSet row, String column) throws SQLException {
        long value = row.getLong(column);
        return row.wasNull() ? null : value;
    }

    private static String idText(ResultSet row, String column) throws SQLException {
        return Long.toString(row.getLong(column));
    }
}
