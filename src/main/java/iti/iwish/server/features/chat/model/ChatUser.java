package iti.iwish.server.features.chat.model;

/** Public user summary for chat responses: never email, hash or session data. */
public record ChatUser(String id, String username, String displayName) {}
