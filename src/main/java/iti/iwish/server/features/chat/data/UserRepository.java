package iti.iwish.server.features.chat.data;

import iti.iwish.server.features.chat.model.ChatUser;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

/** Public user summaries for chat. Never reads email, password hash or session data. */
public class UserRepository {

    public Optional<ChatUser> findById(Connection db, long userId) throws SQLException {
        return Sql.findOne(db, "SELECT id, username, display_name FROM users WHERE id=?",
                row -> ChatRows.toUser(row, "id"), userId);
    }
}
