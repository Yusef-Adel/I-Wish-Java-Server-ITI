# i-Wish HTTP contract — v1

Authoritative for both independent repositories. Development source: **Dev** in this server repository. These are team implementation decisions based on the instructor's features, not extra instructor requirements. Agree changes here in a feature PR targeting Dev before changing wire behavior. F13 provides infrastructure and schema; feature owners implement their own controllers, services, repositories, client APIs and screens.

## Implementation status

| Status | Surface | Owner |
| --- | --- | --- |
| Implemented, public | `GET /api/health`, `GET /api/ready`, common JSON/errors/routing | F13 Youssef |
| Implemented in F01/F09 feature branch | Registration, sessions, current user and exact username lookup | F01 Youssef |
| Contract only, not registered | Friends, requests, own/friend wishlists | F02–F05 Rokaya |
| Contract only, not registered | Catalog, contributions, completion and contributor notifications | F06–F08 Ramez |
| Implemented in F01/F09 feature branch | Inbox/read state, recipient gift reveal and contributor MP4 upload/private download | F09 Youssef |
| Implemented | Direct and secret item conversations, messages, persisted history and Seen | F10–F12 Soliman |
| Proposed in profile feature branch | Owner profile settings, private photo and password change | Account settings |
| Implemented in home dashboard feature branch | Authenticated home summary and private search | Home dashboard |

### Home dashboard

`GET /api/me/home` requires a bearer session. Optional `q` is one URL-encoded, trimmed string of at most 80 Unicode code points; duplicate or unknown parameters and malformed encoding return 400. Blank or absent `q` returns no search results. Other methods return 405.

Response: `{"displayName":"Sara","wishCount":2,"upcomingBirthdayCount":1,"giftsInProgressCount":1,"birthdays":[{"id":"3","displayName":"Omar","daysUntil":5}],"giftsInProgress":[{"wishItemId":"7","name":"Camera","recipientId":"3","recipientName":"Omar","imageUrl":null,"fundedAmount":"25.00","targetAmount":"100.00","currency":"EGP"}],"recentActivity":[{"kind":"GIFT_RECEIVED","text":"Your gift is ready","createdAt":"2026-12-21T12:00:00Z","giftId":"9"}],"searchResults":[{"kind":"FRIEND","id":"3","label":"Omar","detail":"omar"}]}`.

`wishCount` counts non-removed entries on the actor's active wishlist. `upcomingBirthdayCount` counts accepted friends with birthdays in the next 30 days inclusive; the response reveals only `daysUntil`, observing February 29 on February 28 in non-leap years. `giftsInProgressCount` counts distinct active friend wishes with a contribution from the actor and a currently accepted friendship. Each count is computed independently of its list limit. Birthday and gift lists contain at most 100 entries; use their counts to detect truncation. Birthday order is days until birthday then numeric user ID. Gift order is the actor's latest contribution time then wish ID, descending. The gift total includes all contributions but reveals no contributor identities. Recent activity has at most 10 rows: the actor's notifications, accepted friendship events, outgoing contributions and incoming direct messages from currently accepted friends. It excludes other contributors' activity and all secret chat. Search returns at most 20 own nonremoved catalog wishes and accepted friends by case-insensitive literal substring of name or username. The result `kind` is `WISH` or `FRIEND`; `detail` is wishlist title or friend username.

An unimplemented route returns 404, not a fake success or an authentication response. F01/F09 are pending review in paired feature PRs; Dev gains them only after merge. F08 still creates completion/notification records; F09 reads those records and attaches videos. See [integration guide](F01_F09_INTEGRATION.md).

## Transport, types and errors

Default origin `http://localhost:9000`; LAN demo binds `IWISH_HTTP_HOST=0.0.0.0`. Use the server LAN address on every client. Plain HTTP is suitable only for the trusted demo LAN; use HTTPS before using real credentials over an untrusted network. No JDBC or DB credentials go to clients. There is no shared Maven module. Gson 2.13.2 is the JSON library in each standalone build ([upstream release](https://github.com/google/gson/releases/tag/gson-parent-2.13.2)).

- Paths are case-sensitive, with no trailing slash. Ignore unknown response fields. Feature controllers must reject unknown request fields with 400 to catch misspellings. No method override. No implicit HEAD or OPTIONS support.
- JSON is UTF-8, `Content-Type: application/json; charset=utf-8`. JSON bodies must be objects, at most 65,536 bytes. `HttpRequests.jsonObject` enforces content type, strict JSON, UTF-8 and actual streamed size. Feature controllers enforce field types, lengths, required fields and ranges; never coerce a numeric/string/boolean value to another type. Clients send `Accept: application/json`.
- IDs are positive signed MySQL BIGINTs represented as **decimal strings** in JSON, e.g. `"42"`; path IDs are positive decimal segments. Never infer permission from knowing an ID. Dynamic router templates accept numeric segments; invalid shapes return 404, out-of-range IDs return 400 after parsing.
- Money is a **string** with exactly two decimal places, e.g. `"250.00"`, greater than zero and at most `"9999999999.99"`. Use Java BigDecimal and SQL DECIMAL(12,2), never double. Initial currency is **EGP only**; this is a documented demo assumption. No currency conversion, balance, card processing or real payment gateway is implemented.
- Timestamps are ISO-8601 UTC strings, e.g. `"2026-12-07T19:00:00Z"`; DB sessions and TIMESTAMP values use UTC. Optional response fields are omitted unless the examples explicitly show null.
- Text length limits are Unicode code points; trim outside whitespace, preserve interior text. Email is trimmed/lowercased consistently using Locale.ROOT; username is trimmed ASCII `[A-Za-z0-9_]{3,32}` with case-insensitive uniqueness. Display name 1–80, wishlist title 1–100, catalog name 1–120, wish note 0–500, message body 1–2000 with at least one visible character (only non-breaking/zero-width characters → 400). Passwords are never trimmed or normalized.
- Lists use `{"items":[...],"nextAfterId":null}`. Query `afterId` is an exclusive decimal-string cursor (default absent), `limit` integer 1–100 (default 50). Sort by ID ascending and return the last returned ID as nextAfterId only when more rows exist. Invalid/unknown query parameters return 400. History polling uses the same cursor. Pagination is a live view, not a snapshot.
- Success: 200 read/update/idempotent replay, 201 create (with Location), 204 delete/logout/mark read with no body. No universal `data` wrapper.
- Errors have exactly this stable envelope (message is displayable, code is for application logic):

```json
{"error":{"code":"VALIDATION_ERROR","message":"amount must have exactly two decimal places."}}
```

| HTTP | Codes / meaning |
| --- | --- |
| 400 | INVALID_JSON, INVALID_ID, VALIDATION_ERROR, INVALID_QUERY, INVALID_VIDEO |
| 401 | UNAUTHENTICATED: missing, invalid, expired or revoked bearer; include `WWW-Authenticate: Bearer` |
| 403 | FORBIDDEN: authenticated user cannot perform action; INVALID_CURRENT_PASSWORD |
| 404 | NOT_FOUND, NO_PROFILE_PHOTO; also conceal another user's private conversation/media/notification |
| 405 | METHOD_NOT_ALLOWED with Allow listing registered methods |
| 409 | USERNAME_TAKEN, EMAIL_TAKEN, REQUEST_CONFLICT, ALREADY_FRIENDS, WISH_LOCKED, OVERFUNDED, IDEMPOTENCY_CONFLICT, VIDEO_ALREADY_SET |
| 413 | PAYLOAD_TOO_LARGE |
| 415 | UNSUPPORTED_MEDIA_TYPE |
| 500 | INTERNAL_ERROR; never return SQL, stack traces, passwords or tokens |
| 503 | MEDIA_UNAVAILABLE for missing stored video; DATABASE_UNAVAILABLE; unavailable connection, missing configuration or schema |

Response headers include `Cache-Control: no-store` and `X-Content-Type-Options: nosniff`. Clients retain form state on errors and allow retry. Do not log authorization headers, passwords or request bodies. There is no retry of monetary POSTs with a new key after an uncertain response.

## Implemented diagnostics (F13)

`GET /api/health` → 200 `{"status":"ok"}`, no authentication or database access. Its existing body and offline-client feedback remain stable.

`GET /api/ready` → 200 `{"status":"ready","database":"ok","schemaVersion":1}` after a real SQL query confirms schema version 1. Missing config, failed connection/query, or missing schema marker → 503 DATABASE_UNAVAILABLE. This confirms connectivity and the installation marker; it does not audit every table or simulate domain transactions. Public response contains no server credentials or JDBC URL. Unsupported methods → 405; HEAD has no response body. Unknown paths → 404.

## Accounts and session identity (F01, implemented in this branch)

Public:

| Method and route | Request | Success |
| --- | --- | --- |
| POST `/api/accounts` | `{"username":"sara","email":"sara@example.test","displayName":"Sara","password":"a-long-demo-password","birthDate":"2000-02-29"}` | 201 user; Location `/api/me` |
| POST `/api/sessions` | `{"username":"sara","password":"a-long-demo-password"}` | 201 session below; Location `/api/session` |

Protected:

| Method and route | Request | Success |
| --- | --- | --- |
| GET `/api/me` | none | 200 current user |
| DELETE `/api/session` | none | 204; revoke current token |
| GET `/api/users?username=sara` | exact normalized username; no list pagination | 200 `{"items":[{"id":"2","username":"sara","displayName":"Sara"}]}` or empty items; never email/hash/session |

User response: `{"id":"2","username":"sara","email":"sara@example.test","displayName":"Sara"}`. Email is returned only for the current user/registration. Registration requires a `birthDate` string in exact `YYYY-MM-DD` format, a valid calendar date from 1900-01-01 through today; the date is stored in `users.birth_date` after migration 002, but remains absent from registration, login, current-user and directory responses. Existing accounts may have a NULL date and can still log in. Password: 8–128 code points, reject larger UTF-8 payloads through the global limit. F01 stores a versioned, salted adaptive hash, e.g. PBKDF2WithHmacSHA256 (600,000 iterations, random 16-byte salt, 32-byte hash); compare using constant-time equality. Never store plaintext or reversible passwords. Invalid login always returns the same 401 message. Rate-limit login before exposing beyond the demo LAN.

```json
{"token":"<43-character base64url opaque token>","expiresAt":"2026-12-08T19:00:00Z","user":{"id":"2","username":"sara","email":"sara@example.test","displayName":"Sara"}}
```

Generate 32 random bytes with SecureRandom, encode base64url without padding, persist only SHA-256(token) in sessions.token_hash; expire after 24 hours. This is an opaque session, not JWT. F01 implements `common/auth/SessionService.requireUser(exchange)` returning the DB user ID after expiry/revocation checks, throwing 401 otherwise. This static helper is present and throws SQLException for the central sanitized database error boundary. Every protected feature must call it; never accept `userId`, `ownerId`, `senderId` or `contributorId` from the caller as its identity.

All subsequent protected requests carry `Authorization: Bearer <token>`. Keep the token in client memory tied to the exact server origin; clear it on logout, origin change or 401. ApiClient takes it explicitly and never caches it. Do not put it in URLs, logs, source or preferences. A token from one origin must not be forwarded to another. For tests, create real hashed sessions through controlled fixtures or the registration/login endpoints; never merge a production bypass or an X-User-Id convention.

## Owner profile settings (proposed migration 005)

All routes require a bearer token and accept no query string. The server derives the owner from the session; no route accepts a user ID. Email and username are immutable. Birth date and photo are private to the owner.

| Method and route | Request | Success |
| --- | --- | --- |
| GET `/api/me/profile` | none | 200 profile |
| PUT `/api/me/profile` | exactly `{"displayName":"Sara","phone":null,"birthDate":"2000-02-29"}` | 200 updated profile |
| GET `/api/me/profile/photo` | none | 200 `{"contentType":"image/jpeg","data":"<base64>"}`; absent → 404 NO_PROFILE_PHOTO |
| PUT `/api/me/profile/photo` | exactly `{"contentType":"image/jpeg","data":"<base64>"}`; PNG also allowed | 204 |
| DELETE `/api/me/profile/photo` | none | 204, including when absent |
| POST `/api/me/profile/password` | exactly `{"currentPassword":"...","newPassword":"..."}` | 204 and every session revoked; wrong current → 403 INVALID_CURRENT_PASSWORD |

Profile: `{"id":"3","username":"sara","email":"sara@example.test","displayName":"Sara","phone":null,"birthDate":null,"hasPhoto":false,"wishCount":0,"friendCount":0,"giftsChippedInCount":0}`. Wish count includes nonremoved items on an active wishlist; friend count includes accepted friendships; gift count includes distinct wish items ever contributed to. Phone trims outer whitespace and blank becomes null; it accepts 7–15 digits and `+() -` separators within 32 characters. Display name trims outer whitespace and accepts 1–80 Unicode code points with no controls. Birth date must be a valid ISO date from 1900-01-01 through today; a legacy null may remain null, but a date cannot be cleared after set. Password length is 8–128 code points. Photo JSON fits the global 65,536-byte limit; decoded photo is at most 45,000 bytes, actual format must match declared JPEG/PNG, dimensions are 1–512 each, and metadata is stripped by re-encoding before storage. Login and password change serialize on the user row; password change revokes all sessions atomically.

## Friendships and requests (F02/F03, contract only)

All require a session. A single canonical pair row prevents reverse duplicates and self-requests. `requestedBy` preserves direction. IDs refer to friendships rows.

| Method and route | Request / visibility | Success |
| --- | --- | --- |
| POST `/api/friend-requests` | `{"recipientId":"3"}` | 201 friendship, Location `/api/friend-requests/7` |
| GET `/api/friend-requests?direction=incoming` | direction incoming/outgoing, default incoming; pagination allowed | 200 list of pending friendships |
| GET `/api/friend-requests/{id}` | either participant only | 200 friendship |
| PUT `/api/friend-requests/{id}` | `{"decision":"ACCEPT"}` or `"DECLINE"`; only recipient of pending request | 200 friendship |
| DELETE `/api/friend-requests/{id}` | only sender, cancel pending request | 204; transition to REMOVED |
| GET `/api/friends` | accepted relationships involving current user; pagination by friendship ID | 200 list of `{"id":"7","friend":{"id":"3","username":"omar","displayName":"Omar","daysUntilBirthday":12}}` |
| DELETE `/api/friends/{friendUserId}` | either participant | 204; ACCEPTED → REMOVED, preserve history |
| GET `/api/friends/search?search=...` | search users; birthday countdown is visible only for accepted friends | 200 users with `daysUntilBirthday` integer or null; never a birth date/year |

Friend summaries include nullable `daysUntilBirthday` (0–366) for accepted friends, computed server-side from the date and current day. Search results for strangers, pending requests, and removed relationships return null. The full birth date and birth year are never included in Friends responses. A legacy NULL date returns null; Feb 29 follows `LocalDate.withYear` behavior in non-leap years.

Friendship: `{"id":"7","requester":{"id":"2","username":"sara","displayName":"Sara"},"recipient":{"id":"3","username":"omar","displayName":"Omar"},"status":"PENDING"}`.

Lock existing pair when transitioning. Same pending outgoing retry returns 200 same row; opposite pending request returns 409 REQUEST_CONFLICT (recipient explicitly accepts/declines). Accepted pair → 409 ALREADY_FRIENDS. A new request may reopen DECLINED/REMOVED row, updating requested_by and timestamps. Repeat accept/decline is 200 only if same decision and actor; incompatible state → 409 REQUEST_CONFLICT. Removing an already removed friendship/cancelled request is 204 for its authorized actor. Other actors cannot act on requests. Concurrent insert collision must reload/handle canonical row; do not return 500.

Removing friendship blocks future wishlist access, contributions, and chat read/write; it does not erase contributions, completion notifications or saved messages. Re-friending restores access subject to chat rules below.

## Catalog and wishlists (F04/F05/F06, contract only)

| Method and route | Request / rule | Success |
| --- | --- | --- |
| GET `/api/catalog` | active catalog, pagination | 200 catalog list |
| GET `/api/catalog/{id}` | active item | 200 catalog item |
| GET `/api/me/wishlist` | own active wishlist | 200 wishlist; absent/deleted list → 404 |
| POST `/api/me/wishlist` | `{"title":"My wishes"}`; only if absent/deleted | 201 wishlist; Location `/api/me/wishlist`; active existing → 409 REQUEST_CONFLICT |
| PUT `/api/me/wishlist` | `{"title":"Birthday wishes"}` | 200 wishlist metadata (id, ownerId, title) |
| DELETE `/api/me/wishlist` | reject if any entry has contributions or completion | 204; soft-delete list and mark active entries REMOVED |
| GET `/api/me/wishlist/items` | pagination, excludes REMOVED | 200 wish item list; absent/deleted own list → 200 with empty items |
| POST `/api/me/wishlist/items` | `{"catalogItemId":"5","note":"Blue please"}` | 201 wish item; Location `/api/wish-items/12` |
| PUT `/api/me/wishlist/items/{id}` | `{"note":"Green please"}` | 200 wish item; owner only, ACTIVE only |
| DELETE `/api/me/wishlist/items/{id}` | owner only; no contributions/completion | 204; soft-remove; locked item → 409 WISH_LOCKED |
| GET `/api/friends/{friendUserId}/wishlist` | accepted friend, active list | 200 wishlist metadata |
| GET `/api/friends/{friendUserId}/wishlist/items` | accepted friend; pagination | 200 wish item list |
| GET `/api/wish-items/{id}` | owner or current accepted friend of owner | 200 wish item |

Catalog item: `{"id":"5","name":"Demo book","description":"Fictional item","price":"250.00","currency":"EGP"}`; optional imageUrl. Only an administrator populates catalog through prepared/manual SQL in this iteration; no public catalog write API. Retire catalog using active=false; never delete referenced items.

Wishlist metadata: `{"id":"4","ownerId":"3","title":"My wishes"}`. An account can have at most one wishlist, with many entries. Registration leaves the account without a wishlist. F04 shows the first-wish empty state for an account without an active list. Its first-add workflow can create or reopen the list via `POST /api/me/wishlist` before adding the item. When reopening a deleted list, reuse its ID and keep old REMOVED entries hidden. Duplicate catalog entries are allowed as separate wishes. Each wish entry represents one gift.

Wish item: `{"id":"12","wishlistId":"4","catalogItem":{"id":"5","name":"Demo book"},"note":"Blue please","targetAmount":"250.00","fundedAmount":"100.00","remainingAmount":"150.00","currency":"EGP","status":"ACTIVE"}`.

Target price/currency are copied from the active catalog item at addition and remain fixed; clients cannot set them. Changing note never changes funding target. Total funding is SUM(contributions.amount), not a fixed count of contributors. Status ACTIVE/FUNDED/REMOVED. Owner responses show funding progress but no secret conversation or contributor identities before gift completion; completed gift reveal supplies identities. List access failure after friendship removal → 403; missing/deleted resources → 404. No refunds/cancellations of contributions are included; prevent deletion of any funded entry instead. List deletion and item edits lock affected wish rows in ascending ID order so they serialize with contributions.

## Contributions and exactly-once completion (F07/F08, contract only)

`POST /api/contributions`, session required; header `Idempotency-Key: <client-generated UUID>`. Key is ASCII `[A-Za-z0-9_-]{1,64}`; persist/reuse after timeout/retry until response is known. Body:

```json
{"allocations":[{"wishItemId":"12","amount":"150.00"},{"wishItemId":"13","amount":"25.00"}]}
```

1–20 distinct wish items owned by the **same accepted friend**, excluding self; all EGP, ACTIVE, positive amounts, each within remaining funding. No partial application or silent clipping. Invalid shapes/duplicate IDs → 400; missing item → 404; permission/friendship → 403; excess or already funded → 409 OVERFUNDED; removed item → 409 WISH_LOCKED.

201, Location `/api/contributions/22`:

```json
{"id":"22","allocations":[{"contributionId":"31","wishItemId":"12","amount":"150.00"},{"contributionId":"32","wishItemId":"13","amount":"25.00"}],"completedWishItemIds":["12"]}
```

`GET /api/contributions/{id}` returns the same shape to the contributor only. GET with another user's ID → 404. Replay of the same key + normalized allocations → 200 same immutable receipt; same key with different normalized allocations → 409 IDEMPOTENCY_CONFLICT. Normalize allocation order by numeric wishItemId, money to two decimals; hash canonical UTF-8 JSON SHA-256 in request_hash. Keep receipts indefinitely for this coursework app.

Transaction recipe (feature owner must implement/test, F13 supplies schema/helper):

1. Resolve current user. Reserve unique (contributor_id, idempotency_key); on duplicate compare request hash and reconstruct original receipt. Serialize competing retries through the unique key transaction.
2. Lock the canonical friendship row, then all affected wish_items using SELECT ... FOR UPDATE in ascending ID order. Use a current locking read for existing contribution totals (or READ COMMITTED transaction isolation) rather than a stale REPEATABLE READ snapshot. Recheck permissions, list/item state, target and totals **inside** the locks. Wish mutations and friendship removal must follow the same lock order.
3. Insert request and allocations; if new sum equals target, update status FUNDED and insert one gift_completions row (UNIQUE wish_item_id). No overfunding.
4. Insert GIFT_FUNDED notification for each distinct contributor, and GIFT_RECEIVED for the owner, using the unique recipient/completion/kind key. Commit contribution, completion and durable notifications together. A failed allocation rolls everything back. On deadlock retry the entire transaction a small bounded number of times using the same key, never retry only the last statement.
5. Serve notifications by polling stored records; repeat GET does not create events. Video generation/upload attaches afterward and must not delay/rollback funding. Completion is logical gift fulfillment for the demo, not a purchase with a retailer.

The original receipt's completedWishItemIds are the completions created at that request's created_at/transaction, not items completed by later requests. To reconstruct exactly, F08 must join the completion's triggering request ID (see [database design](../database/README.md)).

## Completion, notifications and recipient video (F09 reads/media implemented; F08 event creation remains contract)

| Method and route | Request / rule | Success |
| --- | --- | --- |
| GET `/api/notifications` | own inbox; pagination | 200 notification list |
| PUT `/api/notifications/{id}/read` | `{}`; recipient only, idempotent | 204 |
| GET `/api/gifts/{completionId}` | owner or contributor only, even after unfriend | 200 gift reveal below |
| PUT `/api/gifts/{completionId}/video` | raw `video/mp4`, max 20 MiB / 60 sec; any contributor only | 200 gift reveal; first valid upload wins |
| GET `/api/media/{id}` | authorized gift owner/contributor only; same access as associated gift | 200 raw MP4, Content-Type video/mp4, Content-Length; full-body streaming |

Notification: `{"id":"41","kind":"GIFT_RECEIVED","giftId":"9","wishItemId":"12","createdAt":"2026-12-07T19:00:00Z","readAt":null}`. Contributor gets GIFT_FUNDED instead. No arbitrary user-supplied notification payload.

Gift reveal: `{"id":"9","wishItemId":"12","wishName":"Demo book","recipientId":"3","canUploadVideo":false,"completedAt":"2026-12-07T19:00:00Z","contributors":[{"id":"2","username":"sara","displayName":"Sara"}],"videoStatus":"PENDING"}`. Once ready, videoStatus READY and `"video":{"id":"6","url":"/api/media/6","contentType":"video/mp4","byteSize":102400,"durationSeconds":10}`. Include all distinct contributors, not only the final one. The JavaFX recipient view offers one bundled greeting as soon as an authorized completed gift loads. Playback requires no contributor upload. The existing server media fields and optional endpoints remain compatible with older clients and previously attached private media.

Video limits/formats are team assumptions. Implemented validation accepts nonfragmented, self-contained MP4 with H.264 video (maximum 4096 pixels per dimension), optional AAC audio, valid bounded sample/chunk tables and positive duration up to 60 seconds (metadata rounded up to whole seconds). Wrong Content-Type returns 415 UNSUPPORTED_MEDIA_TYPE; malformed/unsupported MP4 bytes return 400 INVALID_VIDEO; oversize returns 413. Container validation is not full decoder verification: playback also depends on JavaFX/platform codecs. F09 validates actual MP4 bytes and duration server-side (not just extension/MIME), uses generated storage names outside public/static roots, writes to temp then atomically installs file/DB metadata, cleans failed/orphan uploads, and enforces access on every read. Never accept filesystem paths/remote video URLs from clients. A second video upload → 409 VIDEO_ALREADY_SET; no overwriting in v1. Media metadata is stored in MySQL, bytes in server-owned storage configured by IWISH_MEDIA_DIR (default data/media). Keep that directory private, persistent and backed up together with MySQL. Startup does not create gift/completion/notification records. No arbitrary media upload endpoint. The legacy download endpoint streams the complete authorized file. HTTP Range is outside the endpoint contract. Never put the bearer token in the media URL. Media handlers use a separate streaming size limit, not HttpRequests.jsonObject.

## Chat and saved history (F10–F12 implemented)

HTTP polling for the demo; no WebSocket server required. Every endpoint requires a session and performs current authorization on every read/write (including conversation listings and message history).

| Method and route | Request / rule | Success |
| --- | --- | --- |
| POST `/api/conversations/direct` | `{"friendUserId":"3"}`; accepted friend | 201 new or 200 existing conversation; Location `/api/conversations/15` |
| POST `/api/wish-items/{id}/secret-conversation` | `{}`; accepted friend of wish owner, never owner; active/funded item | 201 new or 200 existing item conversation; joins caller if eligible |
| GET `/api/conversations` | caller membership plus current authorization; pagination | 200 conversation list |
| GET `/api/conversations/{id}` | same authorization | 200 conversation |
| GET `/api/conversations/{id}/messages` | same authorization; afterId/limit | 200 message list, ascending ID |
| GET `/api/conversations/{id}/messages/{messageId}` | same authorization | 200 message |
| POST `/api/conversations/{id}/messages` | `{"clientMessageId":"<UUID>","body":"Shall we get this one?"}` | 201 message; Location `/api/conversations/15/messages/19` |
| POST `/api/conversations/{id}/read` | `{"lastReadMessageId":"19"}`; same authorization; message must be in the conversation; never moves backwards | 204 |
| GET `/api/conversations/{id}/messages/{messageId}/seen` | same authorization; only the message's sender (others 403) | 200 `{"seenBy":[user],"notSeenBy":[user]}`, all other members |

Secret chat (F11, `features/chat`): unknown/removed item or deleted list 404, the owner 403, not an accepted friend of the owner 403. The first eligible friend creates the item's conversation (201); later friends join it (200). GET `/api/conversations` lists both kinds.

Seen needs `database/migrations/004_message_seen.sql`.

Direct-chat implementation decisions (F10/F12, `features/chat`): a caller who is not a member of a conversation gets 404 NOT_FOUND on every conversation/message route, so private conversations are not revealed; a member whose direct friendship is no longer ACCEPTED gets 403 FORBIDDEN, and the history stays saved for re-friending. `POST /api/conversations/direct` answers 403 for anyone who is not a current accepted friend (pending, declined, removed or unknown user alike) and 400 for the caller's own ID. `GET /api/conversations` lists DIRECT conversations whose friendship is currently ACCEPTED. Message bodies may contain line breaks and tabs but no other control characters. Opening and sending are race-safe: concurrent opens return one conversation (one 201, the rest 200) and concurrent identical sends return one message.

Conversation: direct `{"id":"15","kind":"DIRECT","friend":{"id":"3","username":"omar","displayName":"Omar"}}`; secret `{"id":"16","kind":"SECRET","wishItemId":"12"}`. Secret chat is unique per **wish item**, never a friend-wide group. Direct pair is canonical min/max user IDs. Creation of conversation and initial memberships is atomic.

Direct conversations have exactly their two participants; they must still be friends for reads/writes. Secret participants are accepted friends of the item's owner who explicitly joined (no contribution required); exclude owner from create/join/list/read/write/history, even if someone supplies a conversation ID. Each member must still be friends with the owner and item/list must not be deleted. Other members need not be friends with each other. Removing a friendship denies access but keeps membership/history for audit and later re-friending. There is no general member-invite endpoint and no client-provided sender identity. Never expose secret IDs, members or message counts in owner wishlist responses.

Message: `{"id":"19","conversationId":"16","sender":{"id":"2","username":"sara","displayName":"Sara"},"body":"Shall we get this one?","createdAt":"2026-12-07T19:00:00Z"}`. Plain text only; escape in the GUI if using HTML rendering. clientMessageId is ASCII `[A-Za-z0-9_-]{1,64}`. Unique (conversation, sender, clientMessageId): identical retry → 200 same message; different body → 409 IDEMPOTENCY_CONFLICT. Save before acknowledging; restart/history must retain messages. No edit/delete in v1. Poll every ~2 seconds while open, stop on navigation/logout, use afterId to avoid duplicate rendering.

## Cross-feature acceptance and remaining decisions

F13 checks shared routing, strict input limits/errors, connection safety, executable schema/constraints and HTTP→MySQL readiness. It does not prove domain authorization, contribution/completion concurrency, password verification or video/chat playback; those belong to the feature implementations and require tests before their own Dev merges.

Confirmed simplifying choices: one wishlist per account; EGP; single gift per entry; snapshot price; no refunds; polling chat; explicit join for item-secret chat; contributor-provided/generated MP4. Revisit these in contract/schema migrations if team requirements change. Do not silently change fields in only one repository. All code starts on a feature branch from latest Dev, PR targets Dev, merge after checks; main promotion is a separate decision.
