
package iti.iwish.server.features.friends;

import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.ApiException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FriendsServiceTest {

    // REMOVE FRIEND TESTS

    @Test
    void removesAcceptedFriendship() throws SQLException {
        FakeFriendsRepository repository = new FakeFriendsRepository(
                new FriendsRepository.FriendshipRow(7, 10, 30, 10, "ACCEPTED")
        );
        FriendsService service = new TestableFriendsService(repository);

        service.removeFriend(10, 30);

        assertEquals(1, repository.removeCalls);
        assertEquals(7, repository.removedFriendshipId);
    }

    @Test
    void cannotRemoveNonExistingFriendship() {
        FakeFriendsRepository repository = new FakeFriendsRepository(null);
        FriendsService service = new TestableFriendsService(repository);

        assertThrows(ApiException.class, () -> service.removeFriend(10, 30));
        assertEquals(0, repository.removeCalls);
    }

    @Test
    void repeatedRemovalDoesNotUpdateAgain() throws SQLException {
        FakeFriendsRepository repository = new FakeFriendsRepository(
                new FriendsRepository.FriendshipRow(7, 10, 30, 10, "REMOVED")
        );
        FriendsService service = new TestableFriendsService(repository);

        service.removeFriend(10, 30);

        assertEquals(0, repository.removeCalls);
    }

    // SEND FRIEND REQUEST TESTS

    @Test
    void createsNewFriendRequest() throws SQLException {
        FakeFriendsRepository repository = new FakeFriendsRepository(null);
        repository.result = friendship("8", "PENDING");

        FriendsService service = new TestableFriendsService(repository);

        FriendsService.SendResult result = service.sendFriendRequest(10, 30);

        assertTrue(result.created());
        assertEquals("8", result.friendship().id());
        assertEquals("PENDING", result.friendship().status());
        assertEquals(1, repository.createCalls);
        assertEquals(10, repository.requestedBy);
    }

    @Test
    void repeatedOutgoingRequestReturnsExistingRequest() throws SQLException {
        FakeFriendsRepository repository = new FakeFriendsRepository(
                new FriendsRepository.FriendshipRow(7, 10, 30, 10, "PENDING")
        );
        repository.result = friendship("7", "PENDING");

        FriendsService service = new TestableFriendsService(repository);

        FriendsService.SendResult result = service.sendFriendRequest(10, 30);

        assertFalse(result.created());
        assertEquals("7", result.friendship().id());
        assertEquals(0, repository.createCalls);
    }

    @Test
    void incomingRequestCausesConflict() {
        FakeFriendsRepository repository = new FakeFriendsRepository(
                new FriendsRepository.FriendshipRow(7, 10, 30, 30, "PENDING")
        );
        FriendsService service = new TestableFriendsService(repository);

        assertThrows(ApiException.class, () -> service.sendFriendRequest(10, 30));
        assertEquals(0, repository.createCalls);
    }

    @Test
    void alreadyAcceptedFriendshipCausesConflict() {
        FakeFriendsRepository repository = new FakeFriendsRepository(
                new FriendsRepository.FriendshipRow(7, 10, 30, 10, "ACCEPTED")
        );
        FriendsService service = new TestableFriendsService(repository);

        assertThrows(ApiException.class, () -> service.sendFriendRequest(10, 30));
        assertEquals(0, repository.createCalls);
    }

    @Test
    void removedFriendshipCanBeReopened() throws SQLException {
        FakeFriendsRepository repository = new FakeFriendsRepository(
                new FriendsRepository.FriendshipRow(7, 10, 30, 10, "REMOVED")
        );
        repository.result = friendship("7", "PENDING");

        FriendsService service = new TestableFriendsService(repository);

        FriendsService.SendResult result = service.sendFriendRequest(10, 30);

        assertTrue(result.created());
        assertEquals("PENDING", result.friendship().status());
        assertEquals(1, repository.reopenCalls);
        assertEquals(10, repository.requestedBy);
    }

    @Test
    void declinedFriendshipCanBeReopened() throws SQLException {
        FakeFriendsRepository repository = new FakeFriendsRepository(
                new FriendsRepository.FriendshipRow(7, 10, 30, 30, "DECLINED")
        );
        repository.result = friendship("7", "PENDING");

        FriendsService service = new TestableFriendsService(repository);

        FriendsService.SendResult result = service.sendFriendRequest(10, 30);

        assertTrue(result.created());
        assertEquals("PENDING", result.friendship().status());
        assertEquals(1, repository.reopenCalls);
        assertEquals(10, repository.requestedBy);
    }

    @Test
    void recipientMustExist() {
        FakeFriendsRepository repository = new FakeFriendsRepository(null);
        repository.recipientExists = false;

        FriendsService service = new TestableFriendsService(repository);

        assertThrows(ApiException.class, () -> service.sendFriendRequest(10, 30));
        assertEquals(0, repository.createCalls);
    }

    // LIST FRIENDS TESTS

    @Test
    void returnsFriendsList() throws SQLException {
        FakeFriendsRepository repository = new FakeFriendsRepository(null);
        repository.friends = List.of(
                friend("5", "30"),
                friend("8", "40")
        );

        FriendsService service = new TestableFriendsService(repository);

        FriendsService.Page page = service.listFriends(10, 0, 10);

        assertEquals(2, page.items().size());
        assertEquals("30", page.items().get(0).friend().id());
        assertEquals("40", page.items().get(1).friend().id());
        assertNull(page.nextAfterId());
    }

    @Test
    void returnsEmptyFriendsList() throws SQLException {
        FakeFriendsRepository repository = new FakeFriendsRepository(null);
        repository.friends = List.of();

        FriendsService service = new TestableFriendsService(repository);

        FriendsService.Page page = service.listFriends(10, 0, 10);

        assertTrue(page.items().isEmpty());
        assertNull(page.nextAfterId());
    }

    @Test
    void limitsFriendsAndReturnsNextAfterId() throws SQLException {
        FakeFriendsRepository repository = new FakeFriendsRepository(null);
        repository.friends = List.of(
                friend("5", "30"),
                friend("8", "40"),
                friend("12", "50")
        );

        FriendsService service = new TestableFriendsService(repository);

        FriendsService.Page page = service.listFriends(10, 0, 2);

        assertEquals(2, page.items().size());
        assertEquals("5", page.items().get(0).id());
        assertEquals("8", page.items().get(1).id());
        assertEquals("8", page.nextAfterId());
        assertEquals(3, repository.requestedFriendsLimit);
    }

    @Test
    void exactLimitDoesNotReturnNextAfterId() throws SQLException {
        FakeFriendsRepository repository = new FakeFriendsRepository(null);
        repository.friends = List.of(
                friend("5", "30"),
                friend("8", "40")
        );

        FriendsService service = new TestableFriendsService(repository);

        FriendsService.Page page = service.listFriends(10, 0, 2);

        assertEquals(2, page.items().size());
        assertNull(page.nextAfterId());
    }

    @Test
    void rejectsInvalidPaginationParameters() {
        FakeFriendsRepository repository = new FakeFriendsRepository(null);
        FriendsService service = new TestableFriendsService(repository);

        assertThrows(ApiException.class, () -> service.listFriends(10, -1, 10));
        assertThrows(ApiException.class, () -> service.listFriends(10, 0, 0));
        assertThrows(ApiException.class, () -> service.listFriends(10, 0, 101));
    }

    // VALIDATION TESTS

    @Test
    void rejectsInvalidRecipientId() {
        FakeFriendsRepository repository = new FakeFriendsRepository(null);
        FriendsService service = new TestableFriendsService(repository);

        assertThrows(ApiException.class, () -> service.sendFriendRequest(10, 0));
        assertEquals(0, repository.createCalls);
    }

    @Test
    void cannotSendFriendRequestToSelf() {
        FakeFriendsRepository repository = new FakeFriendsRepository(null);
        FriendsService service = new TestableFriendsService(repository);

        assertThrows(ApiException.class, () -> service.sendFriendRequest(10, 10));
        assertEquals(0, repository.createCalls);
    }

    @Test
    void cannotRemoveFriendUsingInvalidId() {
        FakeFriendsRepository repository = new FakeFriendsRepository(null);
        FriendsService service = new TestableFriendsService(repository);

        assertThrows(ApiException.class, () -> service.removeFriend(10, 0));
        assertEquals(0, repository.removeCalls);
    }

    @Test
    void cannotRemoveSelfAsFriend() {
        FakeFriendsRepository repository = new FakeFriendsRepository(null);
        FriendsService service = new TestableFriendsService(repository);

        assertThrows(ApiException.class, () -> service.removeFriend(10, 10));
        assertEquals(0, repository.removeCalls);
    }

    // TEST HELPERS

    static Friendship friendship(String id, String status) {
        Friend.FriendUser requester =
                new Friend.FriendUser("10", "user10", "User 10");
        Friend.FriendUser recipient =
                new Friend.FriendUser("30", "user30", "User 30");

        return new Friendship(id, requester, recipient, status);
    }

    static Friend friend(String friendshipId, String userId) {
        Friend.FriendUser friendUser =
                new Friend.FriendUser(userId, "user" + userId, "User " + userId);

        return new Friend(friendshipId, friendUser);
    }

    static class TestableFriendsService extends FriendsService {
        TestableFriendsService(FriendsRepository repository) {
            super(repository);
        }

        @Override
        protected <T> T transaction(Database.Work<T> work) throws SQLException {
            return work.run(null);
        }
    }

    static class FakeFriendsRepository extends FriendsRepository {
        private final FriendshipRow friendship;

        Friendship result = friendship("8", "PENDING");
        boolean recipientExists = true;

        int removeCalls = 0;
        int createCalls = 0;
        int reopenCalls = 0;
        int requestedFriendsLimit = -1;

        long removedFriendshipId = -1;
        long requestedBy = -1;

        List<Friend> friends = List.of();

        FakeFriendsRepository(FriendshipRow friendship) {
            this.friendship = friendship;
        }

        @Override
        public boolean userExists(Connection connection, long userId) {
            return recipientExists;
        }

        @Override
        public Optional<FriendshipRow> findPairForUpdate(
                Connection connection, long lowId, long highId) {
            return Optional.ofNullable(friendship);
        }

        @Override
        public long createPending(
                Connection connection, long lowId, long highId, long requestedBy) {
            createCalls++;
            this.requestedBy = requestedBy;
            return 8;
        }

        @Override
        public void reopenPending(
                Connection connection, long friendshipId, long requestedBy) {
            reopenCalls++;
            this.requestedBy = requestedBy;
        }

        @Override
        public Optional<Friendship> findFriendshipById(
                Connection connection, long friendshipId) {
            return Optional.of(result);
        }

        @Override
        public List<Friend> findFriends(long actorId, long afterId, int limit) {
            requestedFriendsLimit = limit;
            return friends;
        }

        @Override
        public void removeFriend(Connection connection, long friendshipId) {
            removeCalls++;
            removedFriendshipId = friendshipId;
        }
    }
}