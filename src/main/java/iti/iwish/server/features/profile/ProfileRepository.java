package iti.iwish.server.features.profile;

import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.ApiException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;

public final class ProfileRepository {
    public record Photo(String contentType, byte[] bytes) {}

    public Profile get(long actor) throws SQLException {
        try (var connection = Database.openConnection()) { return get(connection, actor); }
    }

    Profile get(Connection connection, long actor) throws SQLException {
        String sql = """
                SELECT u.id,u.username,u.email,u.display_name,u.phone,u.birth_date,
                  (u.profile_photo IS NOT NULL) AS has_photo,
                  (SELECT COUNT(*) FROM wish_items wi JOIN wishlists wl ON wl.id=wi.wishlist_id
                   WHERE wl.owner_id=u.id AND wl.status='ACTIVE' AND wi.status<>'REMOVED') AS wish_count,
                  (SELECT COUNT(*) FROM friendships f WHERE f.status='ACCEPTED'
                   AND (f.user_low_id=u.id OR f.user_high_id=u.id)) AS friend_count,
                  (SELECT COUNT(DISTINCT c.wish_item_id) FROM contributions c
                   JOIN contribution_requests cr ON cr.id=c.request_id WHERE cr.contributor_id=u.id) AS gift_count
                FROM users u WHERE u.id=?
                """;
        try (var query = connection.prepareStatement(sql)) {
            query.setLong(1, actor);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw missingUser();
                var date = rows.getDate("birth_date");
                return new Profile(Long.toString(rows.getLong("id")), rows.getString("username"), rows.getString("email"),
                        rows.getString("display_name"), rows.getString("phone"), date == null ? null : date.toLocalDate().toString(),
                        rows.getBoolean("has_photo"), rows.getLong("wish_count"), rows.getLong("friend_count"), rows.getLong("gift_count"));
            }
        }
    }

    Profile update(long actor, String displayName, String phone, LocalDate birthDate) throws SQLException {
        return Database.transaction(connection -> {
            LocalDate current;
            try (var query = connection.prepareStatement("SELECT birth_date FROM users WHERE id=? FOR UPDATE")) {
                query.setLong(1, actor);
                try (var rows = query.executeQuery()) {
                    if (!rows.next()) throw missingUser();
                    var date = rows.getDate(1);
                    current = date == null ? null : date.toLocalDate();
                }
            }
            if (birthDate == null && current != null) throw new ApiException(400, "VALIDATION_ERROR", "birthDate cannot be cleared once set.");
            try (var query = connection.prepareStatement("UPDATE users SET display_name=?,phone=?,birth_date=? WHERE id=?")) {
                query.setString(1, displayName); query.setString(2, phone);
                if (birthDate == null) query.setNull(3, java.sql.Types.DATE);
                else query.setDate(3, java.sql.Date.valueOf(birthDate));
                query.setLong(4, actor); query.executeUpdate();
            }
            return get(connection, actor);
        });
    }

    public Photo photo(long actor) throws SQLException {
        try (var connection = Database.openConnection(); var query = connection.prepareStatement(
                "SELECT profile_photo_type,profile_photo FROM users WHERE id=?")) {
            query.setLong(1, actor);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw missingUser();
                byte[] bytes = rows.getBytes(2);
                if (bytes == null) throw new ApiException(404, "NO_PROFILE_PHOTO", "No profile photo is set.");
                return new Photo(rows.getString(1), bytes);
            }
        }
    }

    public void setPhoto(long actor, String contentType, byte[] bytes) throws SQLException {
        try (var connection = Database.openConnection(); var query = connection.prepareStatement(
                "UPDATE users SET profile_photo=?,profile_photo_type=? WHERE id=?")) {
            query.setBytes(1, bytes); query.setString(2, contentType); query.setLong(3, actor);
            if (query.executeUpdate() != 1) throw missingUser();
        }
    }

    public void deletePhoto(long actor) throws SQLException {
        try (var connection = Database.openConnection(); var query = connection.prepareStatement(
                "UPDATE users SET profile_photo=NULL,profile_photo_type=NULL WHERE id=?")) {
            query.setLong(1, actor);
            if (query.executeUpdate() != 1) throw missingUser();
        }
    }

    String lockedPasswordHash(Connection connection, long actor) throws SQLException {
        try (var query = connection.prepareStatement("SELECT password_hash FROM users WHERE id=? FOR UPDATE")) {
            query.setLong(1, actor);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw missingUser();
                return rows.getString(1);
            }
        }
    }

    void replacePasswordAndSessions(Connection connection, long actor, String hash) throws SQLException {
        try (var query = connection.prepareStatement("UPDATE users SET password_hash=? WHERE id=?")) {
            query.setString(1, hash); query.setLong(2, actor); query.executeUpdate();
        }
        try (var query = connection.prepareStatement("DELETE FROM sessions WHERE user_id=?")) {
            query.setLong(1, actor); query.executeUpdate();
        }
    }

    private static ApiException missingUser() {
        return new ApiException(401, "UNAUTHENTICATED", "Sign in again to continue.");
    }
}
