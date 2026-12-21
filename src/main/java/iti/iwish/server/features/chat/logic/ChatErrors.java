package iti.iwish.server.features.chat.logic;

import iti.iwish.server.common.http.ApiException;

/** Every chat error in one place, so the same status, code and text are never written twice. */
public final class ChatErrors {

    private ChatErrors() {}

    public static ApiException invalid(String message) {
        return new ApiException(400, "VALIDATION_ERROR", message);
    }

    public static ApiException invalidQuery(String message) {
        return new ApiException(400, "INVALID_QUERY", message);
    }

    public static ApiException notFriends() {
        return new ApiException(403, "FORBIDDEN", "You can only message accepted friends.");
    }

    public static ApiException ownerExcluded() {
        return new ApiException(403, "FORBIDDEN", "The wish owner can't join its secret chat.");
    }

    public static ApiException onlySenderSeesReceipts() {
        return new ApiException(403, "FORBIDDEN", "Only the sender can see who read this message.");
    }

    public static ApiException wishItemNotFound() {
        return new ApiException(404, "NOT_FOUND", "Wish item not found.");
    }

    public static ApiException conversationNotFound() {
        return new ApiException(404, "NOT_FOUND", "Conversation not found.");
    }

    public static ApiException messageNotFound() {
        return new ApiException(404, "NOT_FOUND", "Message not found.");
    }

    public static ApiException clientMessageIdReused() {
        return new ApiException(409, "IDEMPOTENCY_CONFLICT", "That clientMessageId was already used for a different message.");
    }
}
