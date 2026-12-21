package iti.iwish.server.features.chat.logic;

import iti.iwish.server.features.chat.data.ConversationRepository;
import iti.iwish.server.features.chat.data.ConversationRepository.Membership;
import iti.iwish.server.features.chat.data.FriendshipRepository;
import iti.iwish.server.features.chat.data.WishItemRepository;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;

/**
 * Decides who may use a conversation. Not a member -> 404 (a private chat is never revealed).
 * DIRECT: the two members must still be friends (403). SECRET: the item must still be open (404),
 * the caller is never its owner (403), and the caller must still be the owner's friend (403).
 * History is always kept, so access comes back after re-friending.
 */
public class ChatAccess {

    private final ConversationRepository conversations;
    private final FriendshipRepository friendships;
    private final WishItemRepository wishItems;

    public ChatAccess() {
        this(new ConversationRepository(), new FriendshipRepository(), new WishItemRepository());
    }

    public ChatAccess(ConversationRepository conversations, FriendshipRepository friendships,
                      WishItemRepository wishItems) {
        this.conversations = Objects.requireNonNull(conversations);
        this.friendships = Objects.requireNonNull(friendships);
        this.wishItems = Objects.requireNonNull(wishItems);
    }

    /** Member and still allowed. Every route that names a conversation id goes through here. */
    public Membership requireAccess(Connection db, long userId, long conversationId, boolean lock) throws SQLException {
        Membership membership = requireMember(db, userId, conversationId);
        switch (membership.kind()) {
            case DIRECT -> requireFriends(db, membership.userLowId(), membership.userHighId(), lock);
            case SECRET -> requireSecretChatAllowed(db, userId, membership.wishItemId(), lock);
        }
        return membership;
    }

    public Membership requireMember(Connection db, long userId, long conversationId) throws SQLException {
        return conversations.findMembership(db, conversationId, userId)
                .orElseThrow(ChatErrors::conversationNotFound);
    }

    /** With lock=true the friendship row is locked FOR SHARE until the transaction ends. */
    public void requireFriends(Connection db, long userA, long userB, boolean lock) throws SQLException {
        if (!friendships.isAcceptedFriend(db, userA, userB, lock)) throw ChatErrors.notFriends();
    }

    /** The item is open, the caller isn't its owner, and the caller is the owner's friend. */
    public void requireSecretChatAllowed(Connection db, long userId, long wishItemId, boolean lock) throws SQLException {
        long ownerId = wishItems.findOwnerOfOpenItem(db, wishItemId).orElseThrow(ChatErrors::wishItemNotFound);
        if (ownerId == userId) throw ChatErrors.ownerExcluded();
        requireFriends(db, userId, ownerId, lock);
    }
}
