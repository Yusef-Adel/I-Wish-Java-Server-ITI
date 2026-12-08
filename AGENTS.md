# i-Wish repository instructions

## Read first

Read this file, README.md and docs/FEATURE_STRUCTURE.md before editing. Read the assigned Trello feature and the relevant sections of the authoritative server docs/HTTP_API.md and database/schema.sql. Use the current checkout and remote Dev as truth; earlier chat history/planning notes may describe the former combined repository.

- Team handoff: https://github.com/Yusef-Adel/I-Wish-Java-Server-ITI/blob/Dev/docs/TEAM_HANDOFF.md
- HTTP contract: https://github.com/Yusef-Adel/I-Wish-Java-Server-ITI/blob/Dev/docs/HTTP_API.md
- Database setup/rules: https://github.com/Yusef-Adel/I-Wish-Java-Server-ITI/blob/Dev/database/README.md
- UI guide: https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI/blob/Dev/docs/UI_DESIGN_SYSTEM.md
- Board: https://trello.com/b/WiAppMsd/iwish-java-project-iti

If a private link is inaccessible, use an authorized local companion checkout. Do not guess a contract, copy stale planning text, or request credentials in chat. Report the missing source and continue independent work.

## Scope and workflow

Java 21+, JavaFX 21.0.9, JDK HttpServer/HttpClient, Gson, server-only MySQL JDBC, standalone Maven Wrapper builds. No Spring, web frontend, shared parent POM or sibling build dependency. The client and server are separate repositories; when both need changes, use a feature branch and PR in each.

Fetch current origin/Dev before branching, inspect working tree and remote heads, then create feature/<feature-name> from Dev. Never implement directly on Dev/main or overwrite teammate changes. Target PRs at Dev; do not promote to main. Verify changes before merging; perform a merge only when the user has authorized it. Link both affected PRs to the feature card.

Keep classes directly inside features/<feature>/, without controller/api/model subfolders. Client Controller handles JavaFX, Api handles HTTP, model holds feature data; server Controller handles HTTP, Service handles rules, Repository handles prepared SQL. FXML and optional CSS mirror the client feature package under resources. Shared helpers live under common/.

This feature branch implements F01 accounts/session identity and F09 notification reading/gift reveal/video, alongside F13 infrastructure. Review status matters: these helpers are not available on Dev until the paired PRs are approved and merged. Read docs/F01_F09_INTEGRATION.md (server repository) for SessionService.requireUser, ClientSession and the shared navigation integration. Other domain routes remain contracts; inspect the checkout's HTTP_API.md implementation table. Never merge a production authentication bypass. Test missing dependencies with controlled test fixtures, not fake production success.

Use JSON string IDs and two-decimal money strings; use BigDecimal and DECIMAL, never double for money. Server derives actor identity from the bearer session, not caller-supplied user IDs. Recheck ownership/current friendship on protected operations. Keep tokens and credentials out of source, logs, URLs and client preferences.

Treat initial database/schema.sql as the installed v1 baseline; additions require a reviewed numbered migration and matching contract/docs. Never reset an existing DB, auto-run DDL at app startup, or modify existing DB users. Keep financial/chat history. Follow the documented transaction lock order and reuse the supplied transaction connection.

Stitch supplies visual reference, not new feature requirements. Preserve the schema/API when mockups show unsupported birthdays, priorities, email search/login, friend-wide secret chats, dollar currency or fixed contributor-count progress. See the explicit adaptations in UI_DESIGN_SYSTEM.md. No other teammate's features are in scope unless assigned.

## Verification and handoff

Run ./mvnw clean verify in every affected repository (Windows: mvnw.cmd). Add focused tests for new validation, permissions, persistence and concurrency behavior. Use database/README.md for opt-in MySQL tests on an isolated test DB. Run UI smoke/gallery checks when changing JavaFX resources and inspect screenshots. Never claim a skipped test passed.

Report changed files/behavior, tests actually run, pending dependencies, both PR links and remaining integration checks. Feature readiness includes normal/error/empty/loading states and tests, not just compiling or a static screen. F13 still needs separate-machine LAN acceptance and teammate reviewer confirmation. Every member contributes their assigned UI, client, server and SQL work.

## Server integration

Register method/path handlers on Router in ServerApplication. Reuse HttpRequests.jsonObject for bounded strict UTF-8 JSON, HttpResponses.send/error for response encoding, ApiException for safe feature errors, Database.openConnection and Database.transaction for JDBC. Validate field types/unknown fields/ranges in your feature; JSON parsing alone does not enforce them. Use prepared statements and try-with-resources. Pass one transaction Connection through every participating repository call. Controllers must not leak SQL/credentials. Keep /api/health database-independent and /api/ready compatible.
