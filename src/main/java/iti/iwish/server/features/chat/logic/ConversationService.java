package iti.iwish.server.features.chat.logic;

import iti.iwish.server.common.database.Database;
import iti.iwish.server.features.chat.data.ConversationRepository;
import iti.iwish.server.features.chat.data.ConversationRepository.Membership;
import iti.iwish.server.features.chat.data.UserRepository;
import iti.iwish.server.features.chat.model.ChatUser;
import iti.iwish.server.features.chat.model.Conversation;
import iti.iwish.server.features.chat.model.Page;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;

/** Opening, joining, listing and reading conversations (F10, F11). The caller always comes from the session. */
public class ConversationService {

    private final ConversationRepository conversations;
    private final UserRepository users;
    private final ChatAccess access;

    public ConversationService() {
        this(new ConversationRepository(), new UserRepository(), new ChatAccess());
    }

    public ConversationService(ConversationRepository conversations, UserRepository users, ChatAccess access) {
        this.conversations = Objects.requireNonNull(conversations);
        this.users = Objects.requireNonNull(users);
        this.access = Objects.requireNonNull(access);
    }

    /** One conversation per pair: the first open creates it (201), later opens return it (200). */
    public SaveResult<Conversation> openDirect(long actor, long friendId) throws SQLException {
        if (friendId == actor) throw ChatErrors.invalid("You can't start a chat with yourself.");
        return DuplicateSafe.transaction(db -> findOrCreateDirect(db, actor, friendId));
    }

    /**
     * One secret chat per wish item. The first friend creates it (201); later friends join it (200).
     * The owner can never create, join or see it.
     */
    public SaveResult<Conversation> joinSecret(long actor, long wishItemId) throws SQLException {
        return DuplicateSafe.transaction(db -> findOrJoinSecret(db, actor, wishItemId));
    }

    public Page<Conversation> list(long actor, long afterId, int limit) throws SQLException {
        return Database.transaction(db ->
                Page.of(conversations.listVisible(db, actor, afterId, limit + 1), limit, Conversation::id));
    }

    public Conversation get(long actor, long conversationId) throws SQLException {
        return Database.transaction(db -> {
            Membership membership = access.requireAccess(db, actor, conversationId, false);
            return switch (membership.kind()) {
                case DIRECT -> toDirect(conversationId, friendOf(db, actor, membership));
                case SECRET -> toSecret(conversationId, membership.wishItemId());
            };
        });
    }

    private SaveResult<Conversation> findOrCreateDirect(Connection db, long actor, long friendId) throws SQLException {
        access.requireFriends(db, actor, friendId, true);
        ChatUser friend = users.findById(db, friendId).orElseThrow(ChatErrors::notFriends);
        Optional<Long> existingId = conversations.findDirectId(db, actor, friendId);
        if (existingId.isPresent()) return SaveResult.existing(toDirect(existingId.get(), friend));
        long newId = conversations.createDirect(db, actor, friendId);
        return SaveResult.created(toDirect(newId, friend));
    }

    private SaveResult<Conversation> findOrJoinSecret(Connection db, long actor, long wishItemId) throws SQLException {
        access.requireSecretChatAllowed(db, actor, wishItemId, true);
        Optional<Long> existingId = conversations.findSecretId(db, wishItemId);
        if (existingId.isEmpty()) {
            return SaveResult.created(toSecret(conversations.createSecret(db, wishItemId, actor), wishItemId));
        }
        conversations.addMemberIfMissing(db, existingId.get(), actor);
        return SaveResult.existing(toSecret(existingId.get(), wishItemId));
    }

    private ChatUser friendOf(Connection db, long actor, Membership membership) throws SQLException {
        return users.findById(db, membership.otherUserId(actor)).orElseThrow();
    }

    private static Conversation toDirect(long id, ChatUser friend) {
        return Conversation.direct(Long.toString(id), friend);
    }

    private static Conversation toSecret(long id, long wishItemId) {
        return Conversation.secret(Long.toString(id), Long.toString(wishItemId));
    }
}
