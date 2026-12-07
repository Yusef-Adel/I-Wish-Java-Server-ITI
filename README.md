# I Wish Java Server ITI

Java HTTP server and MySQL setup for Youssef, Rokaya, Ramez, and Soliman. Companion JavaFX client: [https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI](https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI).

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

## Build and verify

```bash
./mvnw clean verify
java -jar target/iwish-server-0.1.0-SNAPSHOT.jar
```

Keep `target/lib/` beside the JAR. Checks cover routing, methods, concurrent clients, and missing database configuration.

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

## MySQL

MySQL Connector/J is configured here only. Using an authorized MySQL account, create the initial database explicitly:

```bash
mysql -u YOUR_ADMIN_USER -p < database/schema.sql
```

Domain tables and database users remain to be agreed/created by the team. Set `IWISH_DB_USER`, `IWISH_DB_PASSWORD`, and optionally `IWISH_DB_URL` in the server process environment when implementing database features. The URL defaults to `jdbc:mysql://localhost:3306/iwish`. `config/database.env.example` documents these names; copying it alone does not load it. Never commit real credentials or include them in the client.

Feature repositories call `Database.openConnection()` with try-with-resources and own their prepared SQL statements/transactions. Missing credentials produce an explicit configuration error. The migration does not create accounts, domain tables, or modify an existing database.

## HTTP contract and contribution

[docs/HTTP_API.md](docs/HTTP_API.md) is authoritative for both repositories. Update it when agreeing endpoints and JSON fields with the client owner. Use feature branches and teammate review; link implementation and test evidence to Trello.

## Migration source

Extracted from [https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI/commit/3d94395c9da9ae8d61c381143fedb232d2f0d843](https://github.com/Yusef-Adel/I-Wish-Java-Client-ITI/commit/3d94395c9da9ae8d61c381143fedb232d2f0d843). The renamed client retains the complete original repository history. This server begins with a fresh extraction commit. Domain features remain for the team.
