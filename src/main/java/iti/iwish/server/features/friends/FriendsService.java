
package iti.iwish.server.features.friends;

import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.ApiException;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class FriendsService {
    private final FriendsRepository repository;

    public FriendsService() {
        this(new FriendsRepository());
    }

    public FriendsService(FriendsRepository repository) {
        this.repository = repository;
    }

    public record SendResult(Friendship friendship, boolean created) {}
    public record Page(List<Friend> items, String nextAfterId) {}

    public SendResult sendFriendRequest(long actorId, long recipientId) throws SQLException {
        if (recipientId <= 0) throw invalidId();
        if (actorId == recipientId) {
            throw new ApiException(400, "VALIDATION_ERROR", "You cannot send a friend request to yourself.");
        }

        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                return transaction(connection -> {
                    if (!repository.userExists(connection, recipientId)) {
                        throw new ApiException(404, "NOT_FOUND", "Recipient not found.");
                    }

                    long lowId = Math.min(actorId, recipientId);
                    long highId = Math.max(actorId, recipientId);
                    Optional<FriendsRepository.FriendshipRow> existing =
                            repository.findPairForUpdate(connection, lowId, highId);

                    if (existing.isEmpty()) {
                        long friendshipId = repository.createPending(connection, lowId, highId, actorId);
                        return result(connection, friendshipId, true);
                    }

                    FriendsRepository.FriendshipRow row = existing.get();

                    return switch (row.status()) {
                        case "PENDING" -> {
                            if (row.requestedBy() == actorId) {
                                yield result(connection, row.id(), false);
                            }
                            throw new ApiException(409, "REQUEST_CONFLICT",
                                    "An incoming request already exists. The recipient must accept or decline it.");
                        }
                        case "ACCEPTED" -> throw new ApiException(409, "ALREADY_FRIENDS",
                                "You are already friends.");
                        case "DECLINED", "REMOVED" -> {
                            repository.reopenPending(connection, row.id(), actorId);
                            yield result(connection, row.id(), true);
                        }
                        default -> throw new ApiException(409, "REQUEST_CONFLICT",
                                "The friendship cannot be changed.");
                    };
                });
            } catch (SQLException error) {
                if (attempt == 0 && isRetryablePairRace(error)) continue;
                throw error;
            }
        }

        throw new SQLException("Friend request could not be completed.");
    }

    private SendResult result(java.sql.Connection connection, long friendshipId, boolean created)
            throws SQLException {
        Friendship friendship = repository.findFriendshipById(connection, friendshipId).orElseThrow(
                () -> new SQLException("Friendship row was not found.")
        );
        return new SendResult(friendship, created);
    }

    private static boolean isRetryablePairRace(SQLException error) {
        for (SQLException current = error; current != null; current = current.getNextException()) {
            int code = current.getErrorCode();
            if (code == 1062 || code == 1213 || code == 1205) return true;
            if ("40001".equals(current.getSQLState())) return true;
        }
        return false;
    }

    public Page listFriends(long actorId, long afterId, int limit) throws SQLException {
        if (afterId < 0 || limit < 1 || limit > 100) {
            throw new ApiException(400, "INVALID_QUERY", "Invalid pagination parameters.");
        }

        List<Friend> rows = repository.findFriends(actorId, afterId, limit + 1);
        boolean hasMore = rows.size() > limit;
        List<Friend> items = List.copyOf(rows.subList(0, Math.min(rows.size(), limit)));
        String nextAfterId = hasMore ? items.getLast().id() : null;

        return new Page(items, nextAfterId);
    }

    public void removeFriend(long actorId, long friendUserId) throws SQLException {
        if (friendUserId <= 0 || actorId == friendUserId) throw notFound();

        long lowId = Math.min(actorId, friendUserId);
        long highId = Math.max(actorId, friendUserId);

        transaction(connection -> {
            Optional<FriendsRepository.FriendshipRow> existing =
                    repository.findPairForUpdate(connection, lowId, highId);

            if (existing.isEmpty()) throw notFound();

            FriendsRepository.FriendshipRow row = existing.get();

            if ("REMOVED".equals(row.status())) return null;
            if (!"ACCEPTED".equals(row.status())) throw notFound();

            repository.removeFriend(connection, row.id());
            return null;
        });
    }

    private static ApiException invalidId() {
        return new ApiException(400, "INVALID_ID", "Invalid user ID.");
    }

    private static ApiException notFound() {
        return new ApiException(404, "NOT_FOUND", "Friendship not found.");
    }

    protected <T> T transaction(Database.Work<T> work) throws SQLException {
        return Database.transaction(work);
    }
}
