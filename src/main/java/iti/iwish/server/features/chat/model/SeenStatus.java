package iti.iwish.server.features.chat.model;

import java.util.List;

/** Who has read a message, for its sender only: {"seenBy":[...],"notSeenBy":[...]}. */
public record SeenStatus(List<ChatUser> seenBy, List<ChatUser> notSeenBy) {}
