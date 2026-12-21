# I Wish Java Server ITI

Team Members : 

Youssef Adel 
Soliman Ragab
Rokaya Elshafei
Ramez George

Java HTTP server and MySQL setup for Youssef, Rokaya, Ramez, and Soliman. Companion JavaFX client: [https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI](https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI).

## App walkthrough

i-Wish uses two standalone repositories: this server provides the HTTP API and MySQL persistence, while the [JavaFX client](https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI) provides the desktop interface. Start this server first, then launch the client and point it at `http://localhost:9000`.

The user flow is: register and sign in; connect with friends; create a wishlist from catalog items; contribute to a friend's wish; receive a notification when a gift is complete; then reveal the gift and optionally play its private greeting video. Users can also chat directly with friends or in a secret conversation associated with a wish item. The client README describes the interface flow; [docs/HTTP_API.md](docs/HTTP_API.md) is the authoritative API contract.

## Run

Use JDK 21+ and run from this repository root:

```bash
./mvnw compile exec:java
```

On Windows use `mvnw.cmd compile exec:java`. In NetBeans open this root Maven project. No sibling client checkout or former parent project is needed.

The server listens on `127.0.0.1:9000`; `GET /api/health` returns `{"status":"ok"}`. Press Ctrl+C to stop. The starter health check does not require MySQL credentials and does not assert that the database is connected.

For clients on other machines on a trusted local network:

```bash
./mvnw -Diwish.http.host=0.0.0.0 compile exec:java
```

Enter `http://SERVER_LAN_IP:9000` in those clients and allow the port through the host firewall if needed. Set `-Diwish.http.port=9001` for another port. Environment equivalents are `IWISH_HTTP_HOST` and `IWISH_HTTP_PORT`.

## Desktop server console

On a machine with a desktop session, build and open the server console from this repository:

```bash
./mvnw package
java -cp target/iwish-server-0.1.0-SNAPSHOT.jar iti.iwish.server.features.serverconsole.ServerConsoleApp
```

Use `mvnw.cmd package` on Windows. Keep `target/lib/` beside the JAR and build on the desktop OS to obtain matching JavaFX libraries. The headless commands above remain available.

The console starts with its listener stopped. Choose a local bind address and port, then select **Start server**. The defaults come from the same HTTP environment variables and JVM properties as the headless server. Use `127.0.0.1` for local testing. For a trusted LAN demo, bind to `0.0.0.0` and use the server machine's LAN address in other clients.

**Refresh status** checks HTTP and MySQL readiness through `/api/health` and `/api/ready`. Load the database environment described below before launching the console. **Stop server** and closing the window stop only the HTTP listener created by the console. If the port is already in use, stop the other server process or select a different port.

## Build and verify

```bash
./mvnw clean verify
java -jar target/iwish-server-0.1.0-SNAPSHOT.jar
```

Keep `target/lib/` beside the JAR. Checks cover routing/methods, concurrent clients, strict JSON/UTF-8/body limits, sanitized errors, and missing database configuration. Database integration checks are opt-in below.

## Feature structure

```text
src/main/java/iti/iwish/server/
  ServerApplication.java
  common/http/HttpResponses.java
  common/database/Database.java
  features/health/
    HealthController.java
    HealthService.java
database/schema.sql
config/database.env.example
docs/HTTP_API.md
```

HTTP controllers handle requests/responses; services own feature rules; repositories own MySQL queries. Classes sit directly in each feature package. The health feature needs no repository or database model because it performs no database operation. For Friends use `FriendsController.java`, `FriendsService.java`, `FriendsRepository.java`, and `Friend.java` as needed. See [feature guide](docs/FEATURE_STRUCTURE.md).

## MySQL foundation (F13)

For a new installation, install the initial schema and apply migrations 002 through 005 in order using an authorized MySQL 8.0.16+ administrator:

```bash
mysql -u YOUR_ADMIN_USER -p < database/schema.sql
mysql -u YOUR_ADMIN_USER -p < database/migrations/002_user_birth_date.sql
mysql -u YOUR_ADMIN_USER -p < database/migrations/003-wish-item-priority.sql
mysql -u YOUR_ADMIN_USER -p < database/migrations/004_message_seen.sql
mysql -u YOUR_ADMIN_USER -p < database/migrations/005_user_profile.sql
```

For an existing installation, do not rerun `schema.sql`. Back up the database and apply only migrations that have not already been installed; see [database setup and migration rules](database/README.md). The server never runs DDL automatically.

The schema covers accounts/sessions, friendships, catalog/wishlists, contributions/completion, notifications/video metadata and saved direct/item-secret chats. Setup never resets tables or creates database users. See [database setup, design and transaction rules](database/README.md), including optional fictional catalog seed data.

Provision a restricted application DB account, copy `config/database.env.example` to ignored `config/database.env`, replace placeholders, and explicitly load it before running:

```bash
set -a
source config/database.env
set +a
./mvnw compile exec:java
```

Copying the file alone does not configure the process. On Windows/NetBeans set IWISH_DB_USER, IWISH_DB_PASSWORD and optional IWISH_DB_URL in the run environment. Never put DB credentials in the client or Git. GET `/api/ready` queries MySQL schema version 1; it returns 200 when ready, otherwise a sanitized 503. GET `/api/health` continues working without MySQL.

Normal checks require no database. With an isolated schema installed and its IWISH_DB_* variables loaded, run the opt-in real SQL/HTTP tests:

```bash
IWISH_DB_INTEGRATION=true ./mvnw clean verify
```

CI also installs schema.sql in a disposable MySQL 8.4 service and runs these checks. Repositories use prepared statements and try-with-resources. `Database.transaction(connection -> ...)` commits on success and rolls back SQL/runtime failures. Keep every repository call in that transaction on the supplied connection.

## HTTP contract and contribution

[docs/HTTP_API.md](docs/HTTP_API.md) is authoritative for both repositories. It distinguishes implemented diagnostics/F01/F09 from remaining domain contracts and defines F01 sessions, JSON/error types, friendship states, money/idempotency/completion and chat/media permissions. Client API helpers can send JSON, explicit bearer tokens and retry keys; domain owners validate their fields/permissions and reuse SessionService.requireUser.

Start each feature from latest **Dev**, implement in `feature/<feature-name>`, verify both affected repositories, then open PRs targeting **Dev**. Recheck current Dev before merge and preserve teammate changes. Promotion from Dev to main is separate work. See [feature guide](docs/FEATURE_STRUCTURE.md).

## Migration source

Extracted from [https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI/commit/3d94395c9da9ae8d61c381143fedb232d2f0d843](https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI/commit/3d94395c9da9ae8d61c381143fedb232d2f0d843). The renamed client retains the complete original repository history. This server begins with a fresh extraction commit. Remaining domain features stay assigned to their owners.

## Accounts and recipient gifts (F01/F09)

See [F01/F09 integration and verification](docs/F01_F09_INTEGRATION.md). Accounts create a default wishlist atomically. Bearer sessions are hashed in MySQL and expire after 24 hours. F09 reads real F08 completion/notification rows; it does not generate fake gifts. Contributors can attach one private greeting MP4 per completed gift. Set `IWISH_MEDIA_DIR` to a persistent server-only directory (default `data/media`, ignored by Git); back it up with database metadata. These features are included in this branch.
