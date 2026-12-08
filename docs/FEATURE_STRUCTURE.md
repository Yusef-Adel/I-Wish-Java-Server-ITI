# Feature structure

Use feature folders with classes directly inside them. Keep Java under `src/main/java` and FXML/CSS under matching `src/main/resources` paths so Maven packages them correctly.

## Client example (future Friends feature)

```text
src/main/java/iti/iwish/client/features/friends/
  FriendsController.java  # JavaFX actions and screen state
  FriendsApi.java         # HTTP requests and response mapping
  Friend.java             # Data displayed by this feature
src/main/resources/iti/iwish/client/features/friends/
  friends.fxml
  friends.css             # Optional feature styles
```

The working `connection` feature demonstrates this structure. The application creates dependencies and supplies the controller through FXMLLoader's controller factory. Reuse the application-owned `ApiClient`; close it when the application exits. Controllers do not execute SQL or block the JavaFX thread.

## Server example (future Friends feature)

```text
src/main/java/iti/iwish/server/features/friends/
  FriendsController.java  # HTTP requests, responses, and status codes
  FriendsService.java     # Friendship rules and coordination
  FriendsRepository.java # Prepared MySQL queries and transactions
  Friend.java             # Feature data
```

Register feature HTTP controllers in `ServerApplication`. Use `HttpResponses` for response encoding and `Database.openConnection()` in repositories. Use try-with-resources for JDBC connections/statements/results. The server must validate identity, permissions, and input independently of UI checks.

The health feature illustrates controller/service separation and has no database operation, so it does not need a repository. Add the approved feature roles when implementing a domain feature; do not implement placeholder friends/auth/chat business behavior during this migration.

## Shared code and ownership

- Client common code: HTTP configuration, shared navigation and memory-only session identity, and global styles.
- Server common code: database connections and HTTP response helpers.
- Each feature owns its HTTP operations, models, and SQL rather than duplicating shared connection setup.
- Corresponding client/server models are separate classes; agree their wire fields through the server's `docs/HTTP_API.md`. Neither repository depends on the other's Maven project.
- Existing F01-F14 ownership still applies. A feature owner changes both repositories as needed and links both PRs to the Trello task.

This structure uses standard Java/JavaFX and Java HTTP; it does not add NestJS or another framework. The client UI_DESIGN_SYSTEM.md documents the shared JavaFX baseline; full domain screens remain assigned feature work.

## F13 integration rules

Start from latest Dev; feature PRs target Dev, with main promotion handled separately. Keep feature classes directly in their feature package. Change the authoritative server `docs/HTTP_API.md` before changing wire fields. Its implementation table distinguishes F01/F09 handlers from remaining contracts.

Server: register method/path templates on the shared `Router` in ServerApplication. Use `HttpRequests.jsonObject`, validate fields/types/permissions in your feature, and respond with `HttpResponses.send/error`. Throw ApiException for safe displayable feature errors. SQL failures become sanitized 503; unexpected exceptions become 500. Dynamic IDs use Router.id; do not parse caller identity from resource IDs. Call the implemented common/auth/SessionService.requireUser(exchange) on every protected endpoint; never merge an auth bypass. Use Database.transaction for multi-step SQL and pass its connection through repositories. Read database/README.md for the mandatory lock order and service-only invariants.

Client: use the application-owned ApiClient asynchronously; feature APIs map status/errors and JSON to feature data. Pass bearer tokens explicitly, scoped to server origin, and preserve idempotency keys across uncertain contribution retries. Do not log tokens or passwords. The contract represents IDs/money as strings; use BigDecimal for money. Build each repository independently.

## F01/F09 integration

The F01/F09 feature branch adds accounts, notifications and gift screens plus the reusable session and navigation boundary. Read the [server integration guide](https://github.com/Yusef-Adel/I-Wish-Java-Server-ITI/blob/feature/f01-f09-youssef/docs/F01_F09_INTEGRATION.md) in the matching branch. These changes reach Dev only after review and merge. Keep feature controllers/services/repositories/APIs directly in their feature package; add navigation in ClientApplication and HTTP registration in ServerApplication. No schema migration is required by F01/F09.
