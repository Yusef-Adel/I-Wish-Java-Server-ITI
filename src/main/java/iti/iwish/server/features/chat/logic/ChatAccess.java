package iti.iwish.server.features.chat.logic;

import iti.iwish.server.features.chat.data.ConversationRepository;
import iti.iwish.server.features.chat.data.ConversationRepository.Membership;
import iti.iwish.server.features.chat.data.FriendshipRepository;
import iti.iwish.server.features.chat.model.ConversationKind;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;

/**
 * Decides who may use a conversation:
 * not a member -> 404 (a private chat is never revealed), no longer friends -> 403 (history is kept).
 */
public class ChatAccess {

    private final ConversationRepository conversations;
    private final FriendshipRepository friendships;

    public ChatAccess() {
        this(new ConversationRepository(), new FriendshipRepository());
    }

    public ChatAccess(ConversationRepository conversations, FriendshipRepository friendships) {
        this.conversations = Objects.requireNonNull(conversations);
        this.friendships = Objects.requireNonNull(friendships);
    }

    /** Member and still friends. Every route that names a conversation id goes through here. */
    public Membership requireAccess(Connection db, long userId, long conversationId, boolean lock) throws SQLException {
        Membership membership = requireMember(db, userId, conversationId);
        requireFriends(db, membership.userLowId(), membership.userHighId(), lock);
        return membership;
    }

    /** SECRET conversations answer 404 until F11 adds their own rules. */
    public Membership requireMember(Connection db, long userId, long conversationId) throws SQLException {
        return conversations.findMembership(db, conversationId, userId)
                .filter(membership -> membership.kind() == ConversationKind.DIRECT)
                .orElseThrow(ChatErrors::conversationNotFound);
    }

    /** With lock=true the friendship row is locked FOR SHARE until the transaction ends. */
    public void requireFriends(Connection db, long userA, long userB, boolean lock) throws SQLException {
        if (!friendships.isAcceptedFriend(db, userA, userB, lock)) throw ChatErrors.notFriends();
    }
}
