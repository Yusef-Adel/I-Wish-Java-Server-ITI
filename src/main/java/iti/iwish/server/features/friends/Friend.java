package iti.iwish.server.features.friends;

public record Friend(
        String id,
        FriendUser friend
) {
    public record FriendUser(
            String id,
            String username,
            String displayName,
            String birthDate
    ) {
        public FriendUser(String id, String username, String displayName) {
            this(id, username, displayName, null);
        }
    }
}