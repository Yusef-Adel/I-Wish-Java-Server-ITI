# Database setup and migrations

MySQL **8.0.16+**, including MySQL 8.4; InnoDB, utf8mb4, UTC. CHECK enforcement requires 8.0.16+. Install explicitly into an empty/new `iwish` schema using an authorized administrator:

```bash
# initial schema v1
mysql -u YOUR_ADMIN_USER -p < database/schema.sql
mysql -u YOUR_ADMIN_USER -p < database/migrations/002_user_birth_date.sql
mysql -u YOUR_ADMIN_USER -p < database/migrations/003-wish-item-priority.sql
mysql -u YOUR_ADMIN_USER -p < database/migrations/004_message_seen.sql
mysql -u YOUR_ADMIN_USER -p < database/migrations/005_user_profile.sql
# Optional fictional catalog (run once):
mysql -u YOUR_ADMIN_USER -p < database/dev-seed.sql
```

Neither command is run at server startup. The schema creates `iwish` if absent, then deliberately fails on existing tables; it does not silently certify or mutate an old installation. MySQL DDL auto-commits: if installation fails, inspect/fix the cause before continuing; a partial installation has no schema_version marker and readiness fails. Never delete an existing database to make this script pass. Future changes need numbered, reviewed migrations rather than editing an installed v1 in place. Keep this initial script unchanged after the first shared Dev release.

For an existing v1 database, apply only `database/migrations/002_user_birth_date.sql` once as an administrator. It adds nullable `users.birth_date` as a MySQL DATE and records version 2. Existing accounts remain valid with NULL and can still log in. New registration requires a valid `birthDate` string (`YYYY-MM-DD`, 1900-01-01 through today); apply this migration before deploying the signup change. The date is stored privately and does not appear in account, login, profile or directory responses. Readiness continues checking the compatible v1 installation marker.

Then apply `database/migrations/003-wish-item-priority.sql` and `database/migrations/004_message_seen.sql` once each. 004 adds nullable `conversation_members.last_read_message_id` (chat "Seen": a member has seen every message with an id up to this value) and records version 4.

Apply `database/migrations/005_user_profile.sql` once after 004. It adds nullable phone and private profile photo bytes/type to `users`, constrains stored photo type and size, and records version 5. Existing profiles retain their nullable birth date. Apply with an administrator after a backup; do not run DDL from the application.

An administrator separately provisions a password-protected server account, scoped to the server host and `iwish.*`, with SELECT/INSERT/UPDATE/DELETE only (no GRANT/DDL/FILE/global privileges). No account or password is created by this repository. Use a distinct administrative account for setup; do not run the app as root. MySQL credentials exist only on the server. Avoid passwords on command lines.

## Relationships and ownership

| Tables | Purpose / feature |
| --- | --- |
| users → sessions | Identity and hashed opaque tokens, F01 |
| friendships → two users | Unique unordered pair plus original requester/status, F02/F03 |
| users → wishlists → wish_items → catalog_items | One list/account; many gift entries; price/currency snapshot, F04/F05/F06 |
| contribution_requests → contributions → wish_items | Per-user idempotent batches and immutable amount ledger, F07 |
| gift_completions → wish_items + trigger_request_id | One completion/item; triggering batch reconstructs exact replay receipt, F08 |
| notifications → completion + recipient | Durable deduplicated recipient/contributor notices, F08/F09 |
| gift_completions → media_assets | Optional pending/ready video; metadata only, F09 |
| conversations → wish_item OR canonical direct user pair | Exactly one secret conversation/item, one direct/pair, F10/F11 |
| conversation_members → messages | Persisted history; sender must have a membership, F12 |
| schema_version | Installation marker queried by F13 readiness |

All primary resource IDs are signed BIGINT AUTO_INCREMENT; applications create them, never accept client-assigned IDs. Sessions use SHA-256 binary token hashes. Email/username uniqueness is case-insensitive; normalize in F01 before storage/search. EGP amounts use DECIMAL(12,2), totals use BigDecimal; no floating point. Timestamps use microsecond UTC. Optional videos/reads use nullable references/timestamps. No user profile/birthday/wallet tables were invented for the design concepts.

Foreign keys restrict destructive deletes of financial/chat history. Only expired/revoked sessions may be deleted freely. Feature code uses status transitions for friendship removal, wishlist deletion and wish removal. Keep funded rows, requests, allocations, completion events, recipients and memberships; never cascade financial records away. A deleted list can be reopened with its existing ID; old REMOVED entries stay hidden. Do not remove conversation_members rows referenced by messages.

Useful indexes support inbox/history cursors, canonical friend lookup, member lookup, contribution sums and session expiry. Completion UNIQUE(wish_item_id), contribution retry UNIQUE(contributor_id,idempotency_key), notification UNIQUE(recipient_id,completion_id,kind) and message retry uniqueness are final race guards.

## Rules enforced by services, not CHECK constraints

Cross-row authorization and aggregates cannot be protected by ordinary CHECK constraints. No triggers or stored procedures hide these rules. Feature services **must** enforce them in transactions:

- Actor from the authenticated session; current friendship; wish/list ownership and state.
- Funds do not exceed target; no self contributions; each batch targets one friend's items; ledger immutable.
- `gift_completions.trigger_request_id` must refer to the batch that reaches target. Insert it with status and all notifications in that same transaction. This enables replay responses to retain their original completedWishItemIds.
- Completion total exactly equals target; one notice per distinct contributor plus owner. No notification endpoint can invent arbitrary completion data.
- Direct membership is exactly the pair; secret membership excludes the wish owner. Current friendship is checked on every chat/history/media request. The membership FK alone is not authorization.
- No deletion/edit changing target after funding; lock wish rows when mutating/removing. Use canonical friendship lock first, wish rows ascending next. All affected features must follow that order. Read funding with a current locking read or READ COMMITTED to avoid stale snapshots.
- Media storage path, real format/size/duration, authorized uploader, atomic attachment and orphan cleanup.

Use prepared statements for values, try-with-resources for every statement/result/connection, and `Database.transaction(connection -> ...)` for a multi-step operation. Pass that connection into every repository method in the transaction; opening a second connection breaks atomicity. SQLException/runtime failures roll back; commit happens once on success. No automatic retry in the helper: feature code owns bounded whole-transaction deadlock/idempotency retry.

## Configuration and checks

`config/database.env.example` documents environment variables. Copy to ignored `config/database.env`, replace placeholders and explicitly load in your shell (Bash):

```bash
set -a
source config/database.env
set +a
./mvnw compile exec:java
curl --fail http://localhost:9000/api/ready
```

The file is trusted shell configuration, not an application dotenv parser. Quote shell-special characters in your local values. On Windows set these environment variables in the terminal/NetBeans run environment; copying the file alone does nothing. Default JDBC URL forces UTC. A custom IWISH_DB_URL must retain `connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`. MySQL prepared statements and timeouts are configured in Database. Configure TLS in the URL for non-local database transport.

Normal `./mvnw clean verify` needs no MySQL. To run integration checks, first install schema.sql on an **isolated test database/server**, then apply `database/migrations/002_user_birth_date.sql`, `003-wish-item-priority.sql`, `004_message_seen.sql` and `005_user_profile.sql` in order, then set its IWISH_DB_* environment variables and explicitly opt in:

```bash
IWISH_DB_INTEGRATION=true ./mvnw clean verify
```

These tests insert fictional rows, assert FK/uniqueness/CHECK failures and transaction rollback/commit, then clean up their own data. They do not install/reset a database. Tests also start a real HTTP server and query /api/ready using that MySQL connection. Do not point them at production. Database installation is verified separately by importing the exact SQL with the mysql client. Constraints follow the [MySQL foreign-key reference](https://dev.mysql.com/doc/refman/8.4/en/create-table-foreign-keys.html).
