package iti.iwish.server.features.friends;

import iti.iwish.server.common.database.Database;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class FriendsRepository {
    public record FriendshipRow(
            long id,
            long userLowId,
            long userHighId,
            long requestedBy,
            String status
    ) {}

    public record UserSearchResult(
            Friend.FriendUser user,
            String relationshipStatus
    ) {}

    public boolean userExists(Connection connection, long userId)
            throws SQLException {
        String sql = "SELECT 1 FROM users WHERE id = ?";

        try (var query = connection.prepareStatement(sql)) {
            query.setLong(1, userId);

            try (var rows = query.executeQuery()) {
                return rows.next();
            }
        }
    }

    public Optional<FriendshipRow> findPairForUpdate(Connection connection, long userLowId, long userHighId) throws SQLException {
        String sql = """
                SELECT id, user_low_id, user_high_id, requested_by, status
                FROM friendships
                WHERE user_low_id = ? AND user_high_id = ?
                FOR UPDATE
                """;

        try (var query = connection.prepareStatement(sql)) {
            query.setLong(1, userLowId);
            query.setLong(2, userHighId);

            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }

                return Optional.of(new FriendshipRow(
                        rows.getLong("id"),
                        rows.getLong("user_low_id"),
                        rows.getLong("user_high_id"),
                        rows.getLong("requested_by"),
                        rows.getString("status")
                ));
            }
        }
    }

    public Optional<FriendshipRow> findFriendshipRowByIdForUpdate(Connection connection, long friendshipId) throws SQLException {
        String sql = """
                SELECT id, user_low_id, user_high_id, requested_by, status
                FROM friendships
                WHERE id = ?
                FOR UPDATE
                """;

        try (var query = connection.prepareStatement(sql)) {
            query.setLong(1, friendshipId);

            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }

                return Optional.of(new FriendshipRow(
                        rows.getLong("id"),
                        rows.getLong("user_low_id"),
                        rows.getLong("user_high_id"),
                        rows.getLong("requested_by"),
                        rows.getString("status")
                ));
            }
        }
    }

    public long createPending(Connection connection, long userLowId, long userHighId, long requestedBy) throws SQLException {
        String sql = """
                INSERT INTO friendships
                    (user_low_id, user_high_id, requested_by, status)
                VALUES (?, ?, ?, 'PENDING')
                """;

        try (var query = connection.prepareStatement(
                sql,
                Statement.RETURN_GENERATED_KEYS
        )) {
            query.setLong(1, userLowId);
            query.setLong(2, userHighId);
            query.setLong(3, requestedBy);
            query.executeUpdate();

            try (var keys = query.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Missing friendship ID.");
                }

                return keys.getLong(1);
            }
        }
    }

    public void reopenPending(Connection connection, long friendshipId, long requestedBy) throws SQLException {
        String sql = """
                UPDATE friendships
                SET requested_by = ?,
                    status = 'PENDING',
                    created_at = CURRENT_TIMESTAMP(6)
                WHERE id = ?
                """;

        try (var query = connection.prepareStatement(sql)) {
            query.setLong(1, requestedBy);
            query.setLong(2, friendshipId);

            if (query.executeUpdate() != 1) {
                throw new SQLException("Friendship reopening failed.");
            }
        }
    }

    public void updateStatus(Connection connection, long friendshipId, String status) throws SQLException {
        String sql = """
                UPDATE friendships
                SET status = ?
                WHERE id = ?
                """;

        try (var query = connection.prepareStatement(sql)) {
            query.setString(1, status);
            query.setLong(2, friendshipId);

            if (query.executeUpdate() != 1) {
                throw new SQLException("Friendship status update failed.");
            }
        }
    }

    public void removeFriend(Connection connection, long friendshipId) throws SQLException {
        updateStatus(connection, friendshipId, "REMOVED");
    }

    public Optional<Friendship> findFriendshipById(Connection connection, long friendshipId) throws SQLException {
        String sql = """
                SELECT f.id,
                       f.requested_by,
                       f.status,
                       low.id AS low_id,
                       low.username AS low_username,
                       low.display_name AS low_display_name,
                       high.id AS high_id,
                       high.username AS high_username,
                       high.display_name AS high_display_name
                FROM friendships f
                JOIN users low ON low.id = f.user_low_id
                JOIN users high ON high.id = f.user_high_id
                WHERE f.id = ?
                """;

        try (var query = connection.prepareStatement(sql)) {
            query.setLong(1, friendshipId);

            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }

                long lowId = rows.getLong("low_id");
                long highId = rows.getLong("high_id");
                long requestedBy = rows.getLong("requested_by");

                Friend.FriendUser lowUser = new Friend.FriendUser(
                        Long.toString(lowId),
                        rows.getString("low_username"),
                        rows.getString("low_display_name")
                );

                Friend.FriendUser highUser = new Friend.FriendUser(
                        Long.toString(highId),
                        rows.getString("high_username"),
                        rows.getString("high_display_name")
                );

                Friend.FriendUser requester =
                        requestedBy == lowId ? lowUser : highUser;

                Friend.FriendUser recipient =
                        requestedBy == lowId ? highUser : lowUser;

                return Optional.of(new Friendship(
                        Long.toString(rows.getLong("id")),
                        requester,
                        recipient,
                        rows.getString("status")
                ));
            }
        }
    }

    public List<Friendship> findRequests(long actorId, String direction, long afterId, int limit) throws SQLException {
        String sql = """
                SELECT f.id,
                       f.requested_by,
                       f.status,
                       low.id AS low_id,
                       low.username AS low_username,
                       low.display_name AS low_display_name,
                       high.id AS high_id,
                       high.username AS high_username,
                       high.display_name AS high_display_name
                FROM friendships f
                JOIN users low ON low.id = f.user_low_id
                JOIN users high ON high.id = f.user_high_id
                WHERE (f.user_low_id = ? OR f.user_high_id = ?)
                  AND (
                    (? = 'outgoing' AND f.requested_by = ?)
                    OR
                    (? = 'incoming' AND f.requested_by <> ?)
                  )
                  AND f.id > ?
                  AND f.status = 'PENDING'
                ORDER BY f.id ASC
                LIMIT ?
                """;

        List<Friendship> requests = new ArrayList<>();

        try (var connection = Database.openConnection();
             var query = connection.prepareStatement(sql)) {
            query.setLong(1, actorId);
            query.setLong(2, actorId);
            query.setString(3, direction);
            query.setLong(4, actorId);
            query.setString(5, direction);
            query.setLong(6, actorId);
            query.setLong(7, afterId);
            query.setInt(8, limit);

            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    long lowId = rows.getLong("low_id");
                    long highId = rows.getLong("high_id");
                    long requestedBy = rows.getLong("requested_by");

                    Friend.FriendUser lowUser = new Friend.FriendUser(
                            Long.toString(lowId),
                            rows.getString("low_username"),
                            rows.getString("low_display_name")
                    );

                    Friend.FriendUser highUser = new Friend.FriendUser(
                            Long.toString(highId),
                            rows.getString("high_username"),
                            rows.getString("high_display_name")
                    );

                    requests.add(new Friendship(
                            Long.toString(rows.getLong("id")),
                            requestedBy == lowId ? lowUser : highUser,
                            requestedBy == lowId ? highUser : lowUser,
                            rows.getString("status")
                    ));
                }
            }
        }

        return requests;
    }

    public long countFriends(long actorId) throws SQLException {
        String sql = """
                SELECT COUNT(*)
                FROM friendships
                WHERE (user_low_id = ? OR user_high_id = ?)
                    AND status = 'ACCEPTED'
                """;

        try (var connection = Database.openConnection();
             var query = connection.prepareStatement(sql)) {
            query.setLong(1, actorId);
            query.setLong(2, actorId);

            try (var rows = query.executeQuery()) {
                rows.next();
                return rows.getLong(1);
            }
        }
    }

    public long countRequests(long actorId, String direction) throws SQLException {
        String sql = """
                SELECT COUNT(*)
                FROM friendships
                WHERE (user_low_id = ? OR user_high_id = ?)
                    AND (
                        (? = 'outgoing' AND requested_by = ?)
                        OR
                        (? = 'incoming' AND requested_by <> ?)
                    )
                    AND status = 'PENDING'
                """;

        try (var connection = Database.openConnection();
             var query = connection.prepareStatement(sql)) {
            query.setLong(1, actorId);
            query.setLong(2, actorId);
            query.setString(3, direction);
            query.setLong(4, actorId);
            query.setString(5, direction);
            query.setLong(6, actorId);

            try (var rows = query.executeQuery()) {
                rows.next();
                return rows.getLong(1);
            }
        }
    }

    public List<Friend> findFriends(long actorId, long afterId, int limit, String usernameSearch) throws SQLException {
        String sql = """
                SELECT f.id AS friendship_id,
                       u.id AS friend_id,
                       u.username,
                       u.display_name,
                       u.birth_date
                FROM friendships f
                JOIN users u ON u.id = CASE
                    WHEN f.user_low_id = ? THEN f.user_high_id
                    ELSE f.user_low_id
                END
                WHERE (f.user_low_id = ? OR f.user_high_id = ?)
                    AND f.status = 'ACCEPTED'
                    AND f.id > ?
                    AND (
                        LOWER(u.username) LIKE CONCAT(LOWER(?), '%')
                        OR LOWER(u.display_name) LIKE CONCAT(LOWER(?), '%')
                    )
                ORDER BY f.id ASC
                LIMIT ?
                """;

        List<Friend> friends = new ArrayList<>();

        try (var connection = Database.openConnection();
             var query = connection.prepareStatement(sql)) {
            query.setLong(1, actorId);
            query.setLong(2, actorId);
            query.setLong(3, actorId);
            query.setLong(4, afterId);
            query.setString(5, usernameSearch);
            query.setString(6, usernameSearch);
            query.setInt(7, limit);

            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    Friend.FriendUser friendUser = new Friend.FriendUser(
                            Long.toString(rows.getLong("friend_id")),
                            rows.getString("username"),
                            rows.getString("display_name"),
                            daysUntilBirthday(rows.getDate("birth_date"))
                    );

                    friends.add(new Friend(
                            Long.toString(rows.getLong("friendship_id")),
                            friendUser
                    ));
                }
            }
        }

        return friends;
    }

    static Integer daysUntilBirthday(java.sql.Date value) {
        if (value == null) return null;
        java.time.LocalDate birth = value.toLocalDate(), today = java.time.LocalDate.now();
        java.time.LocalDate next = birth.withYear(today.getYear());
        if (next.isBefore(today)) next = birth.withYear(today.getYear() + 1);
        return Math.toIntExact(java.time.temporal.ChronoUnit.DAYS.between(today, next));
    }

    public List<UserSearchResult> searchUsers(long actorId, String search) throws SQLException {
        String sql = """
                SELECT u.id,
                       u.username,
                       u.display_name,
                       CASE WHEN f.status = 'ACCEPTED' THEN u.birth_date ELSE NULL END AS birth_date,
                       CASE
                           WHEN f.status = 'ACCEPTED' THEN 'FRIENDS'
                           WHEN f.status = 'PENDING' AND f.requested_by = ? THEN 'OUTGOING_PENDING'
                           WHEN f.status = 'PENDING' AND f.requested_by <> ? THEN 'INCOMING_PENDING'
                           ELSE 'NONE'
                       END AS relationship_status
                FROM users u
                LEFT JOIN friendships f
                    ON f.user_low_id = LEAST(?, u.id)
                    AND f.user_high_id = GREATEST(?, u.id)
                WHERE u.id <> ?
                    AND (
                        LOWER(u.username) LIKE CONCAT('%', LOWER(?), '%')
                        OR LOWER(u.display_name) LIKE CONCAT('%', LOWER(?), '%')
                    )
                ORDER BY u.username ASC
                """;

        List<UserSearchResult> users = new ArrayList<>();

        try (var connection = Database.openConnection();
             var query = connection.prepareStatement(sql)) {
            query.setLong(1, actorId);
            query.setLong(2, actorId);
            query.setLong(3, actorId);
            query.setLong(4, actorId);
            query.setLong(5, actorId);
            query.setString(6, search);
            query.setString(7, search);

            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    Friend.FriendUser user = new Friend.FriendUser(
                            Long.toString(rows.getLong("id")),
                            rows.getString("username"),
                            rows.getString("display_name"),
                            daysUntilBirthday(rows.getDate("birth_date"))
                    );

                    users.add(new UserSearchResult(
                            user,
                            rows.getString("relationship_status")
                    ));
                }
            }
        }

        return users;
    }
}