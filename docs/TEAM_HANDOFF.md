# i-Wish — team implementation handoff

Updated: 8 December 2026, with F01/F09 proposed for review. Start from **Dev** in both repositories. This is the shared starting guide; the live repository documents override the Word snapshot when they evolve. Team decisions below implement the instructor scope; generated design concepts do not add requirements.

[Shareable Word guide](I-Wish-Team-Implementation-Guide.docx) — dated overview for teammates; the source documents below remain authoritative.

## 1. Get access and read in this order

Clone both private repositories into sibling directories using your own authorized GitHub access:

```bash
git clone --branch Dev https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI.git
git clone --branch Dev https://github.com/Yusef-Adel/I-Wish-Java-Server-ITI.git
```

Each repo is a standalone Maven/NetBeans project. Do not clone the retired combined project name. No one needs this chat's history or a copy of Youssef's local paths. All agents need the repo files and the current task instructions. Codex reads root AGENTS.md; for another agent explicitly tell it to read that file. A private URL alone does not grant access.

| Order | Read | Why |
| --- | --- | --- |
| 1 | Root AGENTS.md and README.md in each checkout | Team rules, commands and scope |
| 2 | Your assigned Trello feature and this handoff | Ownership and first slice |
| 3 | docs/HTTP_API.md here | Authoritative routes, JSON, permissions and implementation status |
| 4 | database/schema.sql and database/README.md here | Exact schema, setup and transaction rules |
| 5 | docs/FEATURE_STRUCTURE.md in either repo | Agreed class and resource placement |
| 6 | Client docs/UI_DESIGN_SYSTEM.md and docs/design/STITCH_REFERENCE.md | JavaFX styles, visual reference and mockup adaptations |

Client: https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI/tree/Dev

Server: https://github.com/Yusef-Adel/I-Wish-Java-Server-ITI/tree/Dev

Board: https://trello.com/b/WiAppMsd/iwish-java-project-iti

Stitch: https://stitch.google.com/projects/8208628256409612207

## 2. What exists now

Implemented: standalone builds; JavaFX connection screen and async ApiClient; HTTP routing/JSON/error helpers; MySQL connection/transaction helper; full initial schema; setup instructions; GET /api/health and GET /api/ready. Shared JavaFX theme, bundled fonts and a runnable component preview accompany this onboarding handoff.

Implemented in this feature branch, pending paired Dev review: accounts/session identity, notification inbox/read state, gift reveal and contributor greeting upload/private playback, plus shared signed-in navigation. See [F01/F09 integration](F01_F09_INTEGRATION.md) before using these helpers. Not implemented: friendship/wishlist/catalog APIs, contribution/completion event creation, direct/secret chat and their screens. Having tables and endpoint examples is not having those features. The preview contains fictional UI specimens and does not call domain APIs.

F13 evidence: server PR https://github.com/Yusef-Adel/I-Wish-Java-Server-ITI/pull/1 and client PR https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI/pull/1. Builds, isolated MySQL constraints/commit/rollback, and separate client + packaged server → MySQL response were verified on one Linux machine. Separate-machine LAN acceptance and Soliman reviewer confirmation remain pending. GitHub Actions workflows were added but no remote run was observed at the F13 handoff. Windows has not been verified. Check current PR/check state before claiming later results.

## 3. First run

Install JDK 21+; verify java -version. Maven Wrapper downloads dependencies on its first online run. Open each repository root in NetBeans as a Maven project. No manual JavaFX SDK or shared parent project is required.

```bash
# Server checkout, terminal 1
./mvnw clean verify
./mvnw compile exec:java

# Client checkout, terminal 2
./mvnw clean verify
./mvnw javafx:run

# Client checkout, standalone UI component reference (no server needed)
./mvnw -Djavafx.mainClass=iti.iwish.client.common.styles.StylePreviewLauncher javafx:run
```

Windows uses mvnw.cmd instead of ./mvnw. The default client origin is http://localhost:9000. F01/F09 starts at sign-in; use -Diwish.connectionOnly=true for database-independent diagnostics. /api/health returns 200 without DB credentials; /api/ready returns 503 until the DB/schema/environment are ready. An offline connection message is expected when no server is running.

For MySQL development, use MySQL 8.0.16+ and follow database/README.md. An authorized administrator imports database/schema.sql once into an empty iwish database and provisions a restricted server application account. Optional database/dev-seed.sql inserts fictional catalog only; it does not create usable logins. Do not run setup again against existing tables or reset another person's DB.

Copy config/database.env.example to ignored config/database.env, replace placeholders and explicitly export its values in the server process environment. Copying alone does not load it. Bash:

```bash
set -a
source config/database.env
set +a
./mvnw compile exec:java
curl --fail http://localhost:9000/api/ready
```

On Windows set IWISH_DB_USER, IWISH_DB_PASSWORD and optional IWISH_DB_URL in the terminal/NetBeans run environment. Import schema.sql using MySQL Workbench or CMD redirection; PowerShell does not support Bash's < syntax. Keep the URL's UTC options. Never send passwords to agents in chat or put them in the client repository. Each teammate can use their own isolated MySQL instance/schema installation; the demo uses one server-side DB.

For LAN: start server with ./mvnw -Diwish.http.host=0.0.0.0 compile exec:java and point other clients at http://SERVER_LAN_IP:9000. Open the chosen port on the server host as appropriate. MySQL is accessed by the server, not by every client. Reserve the one-server/3–4-client, separate-machine demonstration for the integration check; local processes alone do not prove that requirement.

## 4. Branches and review

Run inside each affected repository; replace the example branch with your feature name:

```bash
git status
git fetch origin
git switch Dev
git pull --ff-only origin Dev
git switch -c feature/f02-f03-friends
```

Start only from a clean tree; preserve unfinished work rather than overwriting it. Implement on the feature branch, commit and push using your authorized account, then open a PR with base **Dev**. If a feature changes both repos, create paired branches/PRs and link them to the same Trello card. Neither repo's Maven build depends on its sibling checkout.

Before merge, recheck current Dev and PR heads, resolve teammate changes safely, and rerun checks for any resulting code changes. Merge only after the applicable review/checks and the user's authorization. Do not merge to main. Dev-to-main promotion is separate team work. Trello progresses with evidence: link PRs and actual tests; do not check reviewer or separate-machine acceptance merely because code compiles.

## 5. Where feature code goes

```text
Client src/main/java/iti/iwish/client/features/friends/
  FriendsController.java   JavaFX actions/state
  FriendsApi.java          HTTP and response mapping
  Friend.java              Feature data
Client src/main/resources/iti/iwish/client/features/friends/
  friends.fxml
  friends.css              Optional feature-specific styles

Server src/main/java/iti/iwish/server/features/friends/
  FriendsController.java   HTTP/status/input boundary
  FriendsService.java      Authorization and rules
  FriendsRepository.java   Prepared SQL and transactions
  Friend.java              Feature data
```

Classes sit directly in the feature package. Do not add controller/api/model subdirectories or a generic mega-controller. Reuse connection feature/controller-factory patterns in the client and health/router patterns in the server.

| Shared code | Use it for |
| --- | --- |
| Client common/http/ApiClient | Async HTTP; JSON, explicit session token and retry key headers |
| Client common/styles/AppTheme and app.css | Bundled fonts and consistent scene/dialog styles |
| Server common/http/Router | Register method/path handlers in ServerApplication |
| Server common/http/HttpRequests | Strict bounded UTF-8 JSON object parsing |
| Server common/http/HttpResponses and ApiException | Stable success/error encoding and safe feature errors |
| Server common/database/Database | openConnection and transaction(connection -> ...) |

A parser is not field validation; each feature still checks unknown fields, types, required values, lengths, ownership and current friendship. SQL uses prepared statements and try-with-resources. A multi-step transaction passes the same Connection through every repository call. Server authorization is mandatory even if a button is hidden in the client.

## 6. Ownership and a suggested first slice

Ownership is settled; the first-slice order is practical advice, not a new instructor requirement. Everyone implements F14 for their own features and contributes across UI, client, server and database handling.

| Member | Assigned work | Suggested first vertical slice |
| --- | --- | --- |
| Youssef | F01 accounts; F09 receiver/video; F13 foundation | F01 registration + login + session lookup, then /api/me; unblock protected features |
| Rokaya | F02 friends; F03 requests; F04 own wishlist; F05 friend wishlist | Request → accept → list friends; then add a catalog wish → view as accepted friend |
| Ramez | F06 catalog; F07 contributions; F08 completion/contributor notifications | Read real catalog rows first; then one atomic contribution and completion receipt |
| Soliman | F10 direct chat; F11 item-specific secret chat; F12 history | Save/send/load direct messages; then item-secret visibility and persisted history |

Dependencies: F01 user/session identity is shared by all protected endpoints. Rokaya supplies friendship authorization and wish ownership/access. Ramez supplies catalog wire data, contribution receipts and completion records. Youssef's F09 consumes completions/contributors and attaches the recipient video. Soliman's chats depend on authenticated users, current friendships and, for secret chat, a specific wishItemId.

Work in parallel on FXML, feature API mapping, repositories and focused service tests against the existing contract. Use controlled test fixtures when a dependency is absent. Do not merge fake production endpoints, trust an X-User-Id header, or quietly implement another member's feature to avoid coordination. Inspect latest Dev first: a dependency may have landed since this snapshot.

## 7. Rules to preserve

- F01 now supplies common/auth/SessionService.requireUser(exchange) on this feature branch; use it after paired PR review/merge. It resolves a hashed opaque bearer token to the current user. Never accept caller-supplied sender/owner/contributor identity as authentication.
- JSON IDs are decimal strings. Money is a two-decimal string and EGP; Java BigDecimal and MySQL DECIMAL(12,2). Progress is total funded amount / target amount, not contributor count.
- Contributions are atomic across their allocation batch, idempotent across retries, capped at remaining funding and restricted to one accepted friend's items. Follow HTTP_API.md for locking, receipt hashes and completion/notification transaction rules.
- Each secret conversation belongs to one wish item. The recipient cannot create/join/list/read/write it. Direct and secret message history is saved server-side. Permissions are checked on every request, not just at creation.
- Initial schema v1 is already shared. A later schema change needs a reviewed numbered migration plus contract/docs updates; do not edit installed v1 to make your local DB appear current. No destructive reset is an ordinary setup step.
- Generic app navigation and shared styling affect everyone. Coordinate any shell/navigation changes and publish a small reusable integration before duplicating it in multiple feature screens.

## 8. UI implementation

Read the client UI guide and recorded Stitch reference. The bundled theme is a usable JavaFX baseline: approved palette/fonts, shared actions/fields/cards/sidebar/dialog/message/progress classes, and a runnable preview. Accounts, inbox and gift/video screens are implemented in the F01/F09 branch. Remaining domain screens and their navigation actions remain feature work.

Apply AppTheme.apply(scene) on the JavaFX thread; also apply it to dialog Scenes (for Dialog, attach app.css to its DialogPane and ensure AppTheme fonts were loaded on the owning Scene). Use global classes first, feature CSS only for the feature's layout. FXML is native JavaFX; do not embed Stitch HTML/Tailwind or introduce a browser frontend.

Visual reference is the actual selected Stitch screen and docs/design/STITCH_REFERENCE.md; behavior is HTTP_API.md. Adapt email-login/search to username conventions, dollars to EGP, fixed friend counts to monetary totals and friend-wide secret chat to item-specific chat. Birthday/phone/profile-edit/priority/password-reset/thank-you flows are not in the current schema/API and must not be invented as implemented features.

## 9. Checks before your PR

Run ./mvnw clean verify in each changed repo. If changing UI resources, run the optional GUI checks on a machine with a display: ./mvnw -Diwish.uiTest=true test. Inspect the actual screen at its target and smaller supported sizes. Check keyboard focus, labels, scrolling, long/empty content, loading, invalid input, offline and server-error behavior. The style preview is a reference, not a substitute for testing your real feature.

For database behavior on an isolated DB with IWISH_DB_* exported: IWISH_DB_INTEGRATION=true ./mvnw clean verify. For separate running apps with a configured server: client ./mvnw -Diwish.liveServer=http://localhost:9000 test. These commands do not implement your feature's permission/concurrency tests for you.

Record tests run versus skipped. A feature PR explains its resulting behavior, matching endpoints/tables, screenshots for UI changes, error/permission cases, cross-feature dependencies and companion PR. Do not claim a multi-machine demo or peer review from a local build.

## 10. Copy this into your agent's new chat

Replace the bracketed task-specific text; do not paste passwords. Give the agent authorized local access to both checkouts, then use:

```text
Implement [Fxx / assigned feature name] for [team member] in i-Wish.
The client and server repositories are separate checkouts. Read both root
AGENTS.md files and their READ FIRST links, the server TEAM_HANDOFF,
relevant HTTP_API sections and schema, and the client UI_DESIGN_SYSTEM
and STITCH_REFERENCE before editing. Use current Dev as the baseline.
Fetch latest Dev and create feature branches in each affected repo.
Reuse existing HTTP/database/theme helpers and the agreed flat feature
packages. Follow the selected Stitch screen visually, but preserve the
contract's identity, EGP, monetary funding and item-secret-chat rules.
Inspect which dependencies actually exist. Use test-only fixtures for
missing dependencies; do not merge auth bypasses or fake production APIs.
Implement only my assigned scope across FXML/UI, client HTTP, server
rules and prepared SQL. Add focused tests, build both affected projects,
inspect UI screenshots, and open paired PRs targeting Dev. Explain what
changed, checks run/skipped and outstanding dependencies. Do not merge
or update main; report the Dev PRs for review. My Trello card: [URL].
```

Suggested task replacement: Rokaya F02/F03 first; Ramez F06 first; Soliman F10/F12 first; Youssef: integrate reviewed F01/F09 helpers; remaining feature owners retain their assigned scope. Each member then takes the next assigned slice after its dependencies are available. If your agent cannot open Stitch, the committed reference, actual JavaFX preview, fonts and styles let it start; obtain access before reproducing any missing specialized artwork.
