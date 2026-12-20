package iti.iwish.server.features.friends;

import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.ApiException;
import java.sql.Connection;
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

    public record SendResult(
            Friendship friendship,
            boolean created
    ) {}

    public record Page(List<Friend> items, String nextAfterId, long totalCount) {}

    public record RequestPage(List<Friendship> items, String nextAfterId, long totalCount) {}

    public SendResult sendFriendRequest(
            long actorId,
            long recipientId
    ) throws SQLException {
        if (recipientId <= 0) {
            throw invalidId();
        }

        if (actorId == recipientId) {
            throw new ApiException(
                    400,
                    "VALIDATION_ERROR",
                    "You cannot send a friend request to yourself."
            );
        }

        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                return transaction(connection -> {
                    if (!repository.userExists(connection, recipientId)) {
                        throw new ApiException(
                                404,
                                "NOT_FOUND",
                                "Recipient not found."
                        );
                    }

                    long lowId = Math.min(actorId, recipientId);
                    long highId = Math.max(actorId, recipientId);

                    Optional<FriendsRepository.FriendshipRow> existing =
                            repository.findPairForUpdate(
                                    connection,
                                    lowId,
                                    highId
                            );

                    if (existing.isEmpty()) {
                        long id = repository.createPending(
                                connection,
                                lowId,
                                highId,
                                actorId
                        );

                        return result(connection, id, true);
                    }

                    FriendsRepository.FriendshipRow row = existing.get();

                    return switch (row.status()) {
                        case "PENDING" -> {
                            if (row.requestedBy() == actorId) {
                                yield result(connection, row.id(), false);
                            }

                            throw new ApiException(
                                    409,
                                    "REQUEST_CONFLICT",
                                    "An incoming request already exists."
                            );
                        }
                        case "ACCEPTED" -> throw new ApiException(
                                409,
                                "ALREADY_FRIENDS",
                                "You are already friends."
                        );
                        case "DECLINED", "REMOVED" -> {
                            repository.reopenPending(
                                    connection,
                                    row.id(),
                                    actorId
                            );

                            yield result(connection, row.id(), true);
                        }
                        default -> throw new ApiException(
                                409,
                                "REQUEST_CONFLICT",
                                "The friendship cannot be changed."
                        );
                    };
                });
            } catch (SQLException error) {
                if (attempt == 0 && isRetryablePairRace(error)) {
                    continue;
                }

                throw error;
            }
        }

        throw new SQLException(
                "Friend request could not be completed."
        );
    }

    public RequestPage listRequests(
            long actorId,
            String direction,
            long afterId,
            int limit
    ) throws SQLException {
        if (!"incoming".equals(direction)
                && !"outgoing".equals(direction)) {
            throw new ApiException(
                    400,
                    "INVALID_QUERY",
                    "Direction must be incoming or outgoing."
            );
        }

        if (afterId < 0 || limit < 1 || limit > 100) {
            throw new ApiException(
                    400,
                    "INVALID_QUERY",
                    "Invalid pagination parameters."
            );
        }

        long totalCount = repository.countRequests(actorId, direction);

        List<Friendship> rows = repository.findRequests(
                actorId,
                direction,
                afterId,
                limit + 1
        );

        boolean hasMore = rows.size() > limit;

        List<Friendship> items = List.copyOf(
                rows.subList(0, Math.min(rows.size(), limit))
        );

        String nextAfterId = hasMore
                ? items.getLast().id()
                : null;

        return new RequestPage(items, nextAfterId, totalCount);
    }

    public Friendship getRequest(
            long actorId,
            long requestId
    ) throws SQLException {
        Friendship friendship;

        try (Connection connection = Database.openConnection()) {
            friendship = repository.findFriendshipById(
                    connection,
                    requestId
            ).orElseThrow(FriendsService::notFound);
        }

        if (!isParticipant(actorId, friendship)) {
            throw new ApiException(
                    403,
                    "FORBIDDEN",
                    "You cannot access this friend request."
            );
        }

        return friendship;
    }

    public Friendship decideRequest(
            long actorId,
            long requestId,
            String decision
    ) throws SQLException {
        if (!"ACCEPT".equals(decision)
                && !"DECLINE".equals(decision)) {
            throw new ApiException(
                    400,
                    "VALIDATION_ERROR",
                    "Decision must be ACCEPT or DECLINE."
            );
        }

        return transaction(connection -> {
            FriendsRepository.FriendshipRow row =
                    repository.findFriendshipRowByIdForUpdate(
                            connection,
                            requestId
                    ).orElseThrow(FriendsService::notFound);

            long recipientId = row.requestedBy() == row.userLowId()
                    ? row.userHighId()
                    : row.userLowId();

            if (recipientId != actorId) {
                throw new ApiException(
                        403,
                        "FORBIDDEN",
                        "Only the recipient can decide this request."
                );
            }

            String targetStatus = "ACCEPT".equals(decision)
                    ? "ACCEPTED"
                    : "DECLINED";

            if ("PENDING".equals(row.status())) {
                repository.updateStatus(
                        connection,
                        requestId,
                        targetStatus
                );
            } else if (!targetStatus.equals(row.status())) {
                throw new ApiException(
                        409,
                        "REQUEST_CONFLICT",
                        "This friend request can no longer be changed."
                );
            }

            return repository.findFriendshipById(
                    connection,
                    requestId
            ).orElseThrow(FriendsService::notFound);
        });
    }

    private boolean isParticipant(
            long actorId,
            Friendship friendship
    ) {
        return friendship.requester().id().equals(Long.toString(actorId))
                || friendship.recipient().id().equals(Long.toString(actorId));
    }

    private SendResult result(
            Connection connection,
            long friendshipId,
            boolean created
    ) throws SQLException {
        Friendship friendship = repository.findFriendshipById(
                connection,
                friendshipId
        ).orElseThrow(
                () -> new SQLException("Friendship row was not found.")
        );

        return new SendResult(friendship, created);
    }

    private static boolean isRetryablePairRace(SQLException error) {
        for (SQLException current = error;
             current != null;
             current = current.getNextException()) {
            int code = current.getErrorCode();

            if (code == 1062 || code == 1213 || code == 1205) {
                return true;
            }

            if ("40001".equals(current.getSQLState())) {
                return true;
            }
        }

        return false;
    }

    public Page listFriends(long actorId, long afterId, int limit, String usernameSearch) throws SQLException {
        if (afterId < 0 || limit < 1 || limit > 100) {
            throw new ApiException(
                    400,
                    "INVALID_QUERY",
                    "Invalid pagination parameters."
            );
        }

        String search = usernameSearch == null ? "" : usernameSearch.trim();

        long totalCount = repository.countFriends(actorId);

        List<Friend> rows = repository.findFriends(
                actorId,
                afterId,
                limit + 1,
                search
        );

        boolean hasMore = rows.size() > limit;

        List<Friend> items = List.copyOf(
                rows.subList(0, Math.min(rows.size(), limit))
        );

        String nextAfterId = hasMore
                ? items.getLast().id()
                : null;

        return new Page(items, nextAfterId, totalCount);
    }
    
        public List<FriendsRepository.UserSearchResult> searchUsers(long actorId, String usernameSearch) throws SQLException {
            String search = usernameSearch == null ? "" : usernameSearch.trim();

            if (search.isEmpty()) {
                return List.of();
            }

            return repository.searchUsers(actorId, search);
        }

    public void cancelRequest(
            long actorId,
            long requestId
    ) throws SQLException {
        transaction(connection -> {
            FriendsRepository.FriendshipRow row =
                    repository.findFriendshipRowByIdForUpdate(
                            connection,
                            requestId
                    ).orElseThrow(FriendsService::notFound);

            if (row.requestedBy() != actorId) {
                throw new ApiException(
                        403,
                        "FORBIDDEN",
                        "Only the sender can cancel this request."
                );
            }

            if ("REMOVED".equals(row.status())) {
                return null;
            }

            if (!"PENDING".equals(row.status())) {
                throw new ApiException(
                        409,
                        "REQUEST_CONFLICT",
                        "Only pending requests can be cancelled."
                );
            }

            repository.updateStatus(
                    connection,
                    requestId,
                    "REMOVED"
            );

            return null;
        });
    }

    public void removeFriend(
            long actorId,
            long friendUserId
    ) throws SQLException {
        if (friendUserId <= 0 || actorId == friendUserId) {
            throw notFound();
        }

        long lowId = Math.min(actorId, friendUserId);
        long highId = Math.max(actorId, friendUserId);

        transaction(connection -> {
            Optional<FriendsRepository.FriendshipRow> existing =
                    repository.findPairForUpdate(
                            connection,
                            lowId,
                            highId
                    );

            if (existing.isEmpty()) {
                throw notFound();
            }

            FriendsRepository.FriendshipRow row = existing.get();

            if ("REMOVED".equals(row.status())) {
                return null;
            }

            if (!"ACCEPTED".equals(row.status())) {
                throw notFound();
            }

            repository.removeFriend(connection, row.id());
            return null;
        });
    }

    private static ApiException invalidId() {
        return new ApiException(
                400,
                "INVALID_ID",
                "Invalid user ID."
        );
    }

    private static ApiException notFound() {
        return new ApiException(
                404,
                "NOT_FOUND",
                "Friendship not found."
        );
    }

    protected <T> T transaction(Database.Work<T> work)
            throws SQLException {
        return Database.transaction(work);
    }
}
