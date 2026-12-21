package iti.iwish.server.features.chat.model;

/** Wire shape from HTTP_API.md: plain-text body, ISO-8601 UTC createdAt, IDs as decimal strings. */
public record Message(String id, String conversationId, ChatUser sender, String body, String createdAt) {}
