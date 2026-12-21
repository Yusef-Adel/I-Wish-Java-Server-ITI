package iti.iwish.server.features.chat.logic;

import iti.iwish.server.common.database.Database;
import iti.iwish.server.features.chat.model.Message;
import iti.iwish.server.features.chat.model.Page;
import iti.iwish.server.features.chat.data.MessageRepository;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;

/** Sending and reading saved messages (F12). Messages are saved before the server answers. */
public class MessageService {

    private final MessageRepository messages;
    private final ChatAccess access;

    public MessageService() {
        this(new MessageRepository(), new ChatAccess());
    }

    public MessageService(MessageRepository messages, ChatAccess access) {
        this.messages = Objects.requireNonNull(messages);
        this.access = Objects.requireNonNull(access);
    }

    public Page<Message> list(long actor, long conversationId, long afterId, int limit) throws SQLException {
        return Database.transaction(db -> {
            access.requireAccess(db, actor, conversationId, false);
            return Page.of(messages.list(db, conversationId, afterId, limit + 1), limit, Message::id);
        });
    }

    public Message get(long actor, long conversationId, long messageId) throws SQLException {
        return Database.transaction(db -> {
            access.requireAccess(db, actor, conversationId, false);
            return messages.findById(db, conversationId, messageId).orElseThrow(ChatErrors::messageNotFound);
        });
    }

    /**
     * Same clientMessageId + same text -> the saved message (200), so a retry never makes a copy.
     * Same clientMessageId + different text -> 409.
     */
    public SaveResult<Message> send(long actor, long conversationId, String clientMessageId, String text)
            throws SQLException {
        String body = MessageBody.clean(text);
        return DuplicateSafe.transaction(db -> findOrSave(db, actor, conversationId, clientMessageId, body));
    }

    private SaveResult<Message> findOrSave(Connection db, long actor, long conversationId,
                                           String clientMessageId, String body) throws SQLException {
        access.requireAccess(db, actor, conversationId, true);
        Optional<Message> previous = messages.findByClientId(db, conversationId, actor, clientMessageId);
        if (previous.isPresent()) return sameMessageOrConflict(previous.get(), body);
        long newId = messages.insert(db, conversationId, actor, clientMessageId, body);
        return SaveResult.created(messages.findById(db, conversationId, newId).orElseThrow());
    }

    private static SaveResult<Message> sameMessageOrConflict(Message previous, String body) {
        if (!previous.body().equals(body)) throw ChatErrors.clientMessageIdReused();
        return SaveResult.existing(previous);
    }
}
