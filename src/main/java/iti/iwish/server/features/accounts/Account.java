package iti.iwish.server.features.accounts;

/** Current-user fields. Public directory responses deliberately omit email. */
public record Account(String id, String username, String email, String displayName) {}
