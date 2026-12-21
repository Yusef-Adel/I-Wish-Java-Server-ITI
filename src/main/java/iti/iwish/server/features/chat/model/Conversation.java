package iti.iwish.server.features.chat.model;

/** Wire shape: {"id":"15","kind":"DIRECT","friend":{...}}. The friend is the other member, relative to the caller. */
public record Conversation(String id, ConversationKind kind, ChatUser friend) {

    public static Conversation direct(String id, ChatUser friend) {
        return new Conversation(id, ConversationKind.DIRECT, friend);
    }
}
