package iti.iwish.server.features.notifications;

public record Notification(String id, String kind, String giftId, String wishItemId,
                           String createdAt, String readAt) {}
