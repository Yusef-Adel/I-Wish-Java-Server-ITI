package iti.iwish.server.features.friends;

public record Friendship(
        String id,
        Friend.FriendUser requester,
        Friend.FriendUser recipient,
        String status
) {}