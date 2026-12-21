package iti.iwish.server.features.chat.model;

/**
 * A conversation as the client sees it. The two kinds have different fields on the wire:
 * direct  {"id":"15","kind":"DIRECT","friend":{...}}  (friend is the other member, relative to the caller)
 * secret  {"id":"16","kind":"SECRET","wishItemId":"12"}
 */
public sealed interface Conversation permits Conversation.Direct, Conversation.Secret {

    String id();

    ConversationKind kind();

    record Direct(String id, ConversationKind kind, ChatUser friend) implements Conversation {}

    record Secret(String id, ConversationKind kind, String wishItemId) implements Conversation {}

    static Conversation direct(String id, ChatUser friend) {
        return new Direct(id, ConversationKind.DIRECT, friend);
    }

    static Conversation secret(String id, String wishItemId) {
        return new Secret(id, ConversationKind.SECRET, wishItemId);
    }
}
