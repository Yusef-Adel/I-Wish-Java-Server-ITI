package iti.iwish.server.features.chat.ui;

import com.sun.net.httpserver.HttpExchange;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.http.HttpRequests;
import iti.iwish.server.common.http.HttpResponses;
import iti.iwish.server.common.http.Router;
import iti.iwish.server.features.chat.logic.ConversationService;
import iti.iwish.server.features.chat.logic.MessageService;
import iti.iwish.server.features.chat.logic.ReadReceiptService;
import iti.iwish.server.features.chat.logic.SaveResult;
import iti.iwish.server.features.chat.model.Conversation;
import iti.iwish.server.features.chat.model.Message;
import iti.iwish.server.features.chat.ui.ChatRequestParser.NewMessage;
import iti.iwish.server.features.chat.ui.ChatRequestParser.PageRequest;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Objects;

/**
 * HTTP routes for chat: direct (F10), secret per wish item (F11), saved history (F12) and "Seen".
 * Each route: who is calling (session), what they sent (parser), then one service call and the response.
 */
public final class ChatController {

    private final ConversationService conversations;
    private final MessageService messages;
    private final ReadReceiptService receipts;

    public ChatController() {
        this(new ConversationService(), new MessageService(), new ReadReceiptService());
    }

    public ChatController(ConversationService conversations, MessageService messages, ReadReceiptService receipts) {
        this.conversations = Objects.requireNonNull(conversations);
        this.messages = Objects.requireNonNull(messages);
        this.receipts = Objects.requireNonNull(receipts);
    }

    public void registerRoutes(Router router) {
        router.add("POST", "/api/conversations/direct", this::openDirect)
                .add("GET", "/api/conversations", this::listConversations)
                .add("GET", "/api/conversations/{id}", this::getConversation)
                .add("GET", "/api/conversations/{id}/messages", this::listMessages)
                .add("POST", "/api/conversations/{id}/messages", this::sendMessage)
                .add("GET", "/api/conversations/{id}/messages/{messageId}", this::getMessage)
                .add("POST", "/api/wish-items/{id}/secret-conversation", this::joinSecret)
                .add("POST", "/api/conversations/{id}/read", this::markRead)
                .add("GET", "/api/conversations/{id}/messages/{messageId}/seen", this::seenStatus);
    }

    private void openDirect(HttpExchange exchange) throws IOException, SQLException {
        long actor = SessionService.requireUser(exchange);
        long friendId = ChatRequestParser.friendUserId(exchange);
        SaveResult<Conversation> result = conversations.openDirect(actor, friendId);
        respondSaved(exchange, result, "/api/conversations/" + result.value().id());
    }

    private void joinSecret(HttpExchange exchange) throws IOException, SQLException {
        long actor = SessionService.requireUser(exchange);
        long wishItemId = ChatRequestParser.wishItemId(exchange);
        ChatRequestParser.emptyBody(exchange);
        SaveResult<Conversation> result = conversations.joinSecret(actor, wishItemId);
        respondSaved(exchange, result, "/api/conversations/" + result.value().id());
    }

    private void listConversations(HttpExchange exchange) throws IOException, SQLException {
        long actor = SessionService.requireUser(exchange);
        PageRequest page = ChatRequestParser.pageRequest(exchange);
        HttpResponses.send(exchange, 200, conversations.list(actor, page.afterId(), page.limit()));
    }

    private void getConversation(HttpExchange exchange) throws IOException, SQLException {
        long actor = SessionService.requireUser(exchange);
        HttpRequests.noQuery(exchange);
        HttpResponses.send(exchange, 200, conversations.get(actor, ChatRequestParser.conversationId(exchange)));
    }

    private void listMessages(HttpExchange exchange) throws IOException, SQLException {
        long actor = SessionService.requireUser(exchange);
        long conversationId = ChatRequestParser.conversationId(exchange);
        PageRequest page = ChatRequestParser.pageRequest(exchange);
        HttpResponses.send(exchange, 200, messages.list(actor, conversationId, page.afterId(), page.limit()));
    }

    private void getMessage(HttpExchange exchange) throws IOException, SQLException {
        long actor = SessionService.requireUser(exchange);
        HttpRequests.noQuery(exchange);
        long conversationId = ChatRequestParser.conversationId(exchange);
        HttpResponses.send(exchange, 200, messages.get(actor, conversationId, ChatRequestParser.messageId(exchange)));
    }

    private void sendMessage(HttpExchange exchange) throws IOException, SQLException {
        long actor = SessionService.requireUser(exchange);
        long conversationId = ChatRequestParser.conversationId(exchange);
        NewMessage message = ChatRequestParser.newMessage(exchange);
        SaveResult<Message> result = messages.send(actor, conversationId, message.clientMessageId(), message.body());
        respondSaved(exchange, result, "/api/conversations/" + conversationId + "/messages/" + result.value().id());
    }

    private void markRead(HttpExchange exchange) throws IOException, SQLException {
        long actor = SessionService.requireUser(exchange);
        long conversationId = ChatRequestParser.conversationId(exchange);
        long lastReadMessageId = ChatRequestParser.lastReadMessageId(exchange);
        receipts.markRead(actor, conversationId, lastReadMessageId);
        HttpResponses.send(exchange, 204, null);
    }

    private void seenStatus(HttpExchange exchange) throws IOException, SQLException {
        long actor = SessionService.requireUser(exchange);
        HttpRequests.noQuery(exchange);
        long conversationId = ChatRequestParser.conversationId(exchange);
        HttpResponses.send(exchange, 200, receipts.seenStatus(actor, conversationId, ChatRequestParser.messageId(exchange)));
    }

    /** 201 when a new row was made, 200 when the existing one came back; Location points at it. */
    private static void respondSaved(HttpExchange exchange, SaveResult<?> result, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        HttpResponses.send(exchange, result.created() ? 201 : 200, result.value());
    }
}
