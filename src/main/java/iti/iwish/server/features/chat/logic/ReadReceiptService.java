package iti.iwish.server.features.chat.logic;

import iti.iwish.server.common.database.Database;
import iti.iwish.server.features.chat.data.MessageRepository;
import iti.iwish.server.features.chat.data.ReadReceiptRepository;
import iti.iwish.server.features.chat.data.ReadReceiptRepository.MemberReadState;
import iti.iwish.server.features.chat.model.ChatUser;
import iti.iwish.server.features.chat.model.Message;
import iti.iwish.server.features.chat.model.SeenStatus;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

/** "Seen": members mark how far they have read; a message's sender can ask who has seen it. */
public class ReadReceiptService {

    private final ReadReceiptRepository receipts;
    private final MessageRepository messages;
    private final ChatAccess access;

    public ReadReceiptService() {
        this(new ReadReceiptRepository(), new MessageRepository(), new ChatAccess());
    }

    public ReadReceiptService(ReadReceiptRepository receipts, MessageRepository messages, ChatAccess access) {
        this.receipts = Objects.requireNonNull(receipts);
        this.messages = Objects.requireNonNull(messages);
        this.access = Objects.requireNonNull(access);
    }

    /** The caller has read up to this message. Never moves backwards. */
    public void markRead(long actor, long conversationId, long lastReadMessageId) throws SQLException {
        Database.transaction(db -> {
            access.requireAccess(db, actor, conversationId, false);
            messages.findById(db, conversationId, lastReadMessageId).orElseThrow(ChatErrors::messageNotFound);
            receipts.markRead(db, conversationId, actor, lastReadMessageId);
            return null;
        });
    }

    /** Who has and hasn't seen the message. Only its sender may ask (403 for everyone else). */
    public SeenStatus seenStatus(long actor, long conversationId, long messageId) throws SQLException {
        return Database.transaction(db -> {
            access.requireAccess(db, actor, conversationId, false);
            Message message = messages.findById(db, conversationId, messageId).orElseThrow(ChatErrors::messageNotFound);
            requireSender(message, actor);
            return toSeenStatus(receipts.listOtherMembers(db, conversationId, actor, messageId));
        });
    }

    private static void requireSender(Message message, long actor) {
        if (!message.sender().id().equals(Long.toString(actor))) throw ChatErrors.onlySenderSeesReceipts();
    }

    private static SeenStatus toSeenStatus(List<MemberReadState> members) {
        return new SeenStatus(membersWhere(members, true), membersWhere(members, false));
    }

    private static List<ChatUser> membersWhere(List<MemberReadState> members, boolean seen) {
        return members.stream().filter(state -> state.seen() == seen).map(MemberReadState::member).toList();
    }
}
