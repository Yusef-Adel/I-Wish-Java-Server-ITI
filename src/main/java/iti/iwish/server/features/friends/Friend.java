package iti.iwish.server.features.friends;

public record Friend(
        String id,
        FriendUser friend
) {
    public record FriendUser(
            String id,
            String username,
            String displayName
    ) {}
}