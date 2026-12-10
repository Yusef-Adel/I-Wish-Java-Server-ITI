# F01/F09 integration for feature owners

8 December 2026. This guide describes the paired `feature/f01-f09-youssef` PRs, pending review. **Dev/main are not updated by this implementation task.** Start new work from current Dev; use these APIs after the reviewer merges both PRs, or explicitly integrate the matching feature branches for development. Do not duplicate authentication or navigation while review is pending.

## What is implemented

F01: registration, username login, current user, logout and authenticated exact-username lookup; salted PBKDF2 password hashes and SHA-256-hashed opaque 24-hour sessions. Client tokens stay in memory for one server origin and clear on logout, origin change, expiry or a matching request's 401. A delayed old login/401 cannot replace or clear a newer session.

F09: stored notification inbox and read state, completed gift with every distinct contributor, and one bundled greeting offered to the recipient without an upload. The server retains its existing optional private media endpoints for compatibility. See [F09 operation and manual dev fixture](F09_GIFT_REVEAL.md).

The birth-date migration adds a nullable database column. `database/schema.sql` remains the installed v1 baseline. Both applications build independently and only the server uses JDBC. F02–F08 and F10–F12 remain with their owners; F09 does not create funding/completion events.

## Server: protect and register your feature

Classes remain directly in `features/friends/` (or your feature), not role subfolders. Register the feature in `ServerApplication.createServer` using the shared Router:

```java
new FriendsController(new FriendsService()).registerRoutes(router);
```

At every protected handler, obtain the actor from the existing boundary:

```java
long actor = SessionService.requireUser(exchange);
HttpRequests.noQuery(exchange); // only for endpoints without query parameters
```

`requireUser` is static, returns a positive database user ID, and throws a safe 401 or SQLException for the central error handler. Never accept X-User-Id or an owner/sender/contributor body field as identity. Validate request fields, current friendship and resource access within your feature. Parse JSON with HttpRequests.jsonObject; use Router.id, HttpResponses and ApiException. Use prepared SQL and Database.transaction with one supplied Connection. The contract and database guide still define money, idempotency and locking.

## Client: reuse dependencies and one navigation shell

`ClientApplication` owns ApiClient, ClientSession and screen navigation. It creates feature APIs and FXMLLoader controllers. Add your real feature action to the existing AppShellController via `addNavigation`, and load its content through the existing composition pattern; do not make another sidebar/window or add placeholder buttons for unfinished endpoints. Keep FXML/CSS under the matching feature resource path.

Protected APIs capture one atomic snapshot before starting asynchronous work:

```java
var auth = session.snapshot().orElseThrow(
    () -> new ApiException(401, "UNAUTHENTICATED", "Sign in again to continue."));
return http.request(auth.serverUrl(), "/api/friends", "GET", null, auth.token(), null)
    .thenApply(response -> {
        if (response.statusCode() == 401)
            session.clearIfToken(auth.serverUrl(), auth.token());
        if (session.revision() != auth.revision())
            throw new java.util.concurrent.CancellationException("Session changed");
        if (response.statusCode() != 200) throw ApiException.fromResponse(response);
        return response.body(); // map and validate your feature response here
    });
```

Never obtain token and origin in separate reads, persist a token, or put it in a URL. Preserve a contribution retry key across uncertain responses. Update controls with Platform.runLater, ignore closed/stale responses, and implement AutoCloseable for controllers that poll or own resources. ClientApplication calls close on navigation/logout/401; stop timers, dispose MediaPlayer and remove temporary files there. ApiClient owns transport shutdown at application exit. Apply the existing AppTheme to scenes and dialogs; use the committed Stitch reference and shared styles.

## Cross-feature boundaries

| Owner | Integration point |
| --- | --- |
| Rokaya F02–F05 | Registration leaves the user without a wishlist. F04 owns the empty state and can create or reopen the list when the user adds the first item. User lookup is exact username and returns public summaries. Use the session actor and enforce current friendships server-side. |
| Ramez F06–F08 | F09 consumes existing gift_completions, contributions, contribution_requests and notifications relationships. Atomically create one completion per wish and one GIFT_RECEIVED notice for owner plus GIFT_FUNDED notice per distinct contributor. Keep trigger_request_id. Do not regenerate notices on GET. F09 owns inbox reads, mark-read and video attachment; F08 owns event creation. |
| Soliman F10–F12 | Reuse the session and application shell. Poll only while the screen is open. Keep secret chat tied to one wish item and hidden from its owner; save history and recheck friendship each request. |

Gift responses add `wishName`, `recipientId` and `canUploadVideo` to the original contract. Consumers ignore unknown response fields. No completion/contributor IDs are fabricated from GUI state. The authoritative [HTTP contract](HTTP_API.md) records all wire details and implemented versus remaining routes.

## Run and verify

Server: install v1 once on an isolated MySQL instance, export IWISH_DB_* as documented in database/README.md, optionally set persistent private IWISH_MEDIA_DIR, then `./mvnw compile exec:java`. Client: `./mvnw javafx:run`, register and log in with a username. `-Diwish.connectionOnly=true` preserves the offline-friendly F13 diagnostic screen. Windows uses mvnw.cmd. No email login/reset/profile extras are implied by the mockup.

Build each repository independently with `./mvnw clean verify`. Server real SQL/HTTP checks: `IWISH_DB_INTEGRATION=true ./mvnw clean verify` after configuring an isolated DB. They create random fixtures and clean their own records; never point tests at real user data. For pre-F08 manual gift testing, follow F09_GIFT_REVEAL.md and explicitly run dev-f09-gift.sql only against fictional accounts in a disposable database.

Client GUI tests require a display and separate JVM invocations (each owns JavaFX startup/exit):

```bash
./mvnw -Dtest=ConnectionUiSmokeTest -Diwish.uiTest=true test
./mvnw -Dtest=AccountsUiSmokeTest -Diwish.accountsUiTest=true test
./mvnw -Dtest=GiftsUiSmokeTest -Diwish.giftsUiTest=true test
./mvnw -Dtest=AppNavigationUiTest -Diwish.navigationUiTest=true test
```

Tests distinguish API transfer/permission checks from actual platform playback. H.264/AAC decoding depends on JavaFX/platform support; a recoverable codec message is not proof of playback. Windows and the separate-machine LAN demonstration require their own acceptance checks. PR review is required before these changes land in Dev; main promotion remains separate.
