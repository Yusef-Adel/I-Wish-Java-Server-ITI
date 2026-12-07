# i-Wish HTTP API contract

This document in I-Wish-Java-Server-ITI is the authoritative contract for the server and I-Wish-Java-Client-ITI. Agree changes here before implementing each domain feature. The client README and Trello reference links should point here.

## Current transport and defaults

- Local HTTP; default server origin `http://localhost:9000`.
- JSON responses use `Content-Type: application/json; charset=utf-8`.
- Each repository builds independently; JSON is the communication boundary, not a shared compiled Java module.
- Default server binding is loopback. For the trusted local-network demo, bind to the LAN address or 0.0.0.0 and configure each client with the server's LAN IP.

## Implemented: GET /api/health

No request body or authentication is required for this starter check. It checks HTTP availability, not database connectivity.

```http
GET /api/health HTTP/1.1
Host: localhost:9000
```

```http
HTTP/1.1 200 OK
Content-Type: application/json; charset=utf-8

{"status":"ok"}
```

The current connection client recognizes this body with optional surrounding whitespace. Keep it stable while restructuring. Choose a JSON library/serialization convention when domain payloads are implemented.

## Implemented route and method errors

| Request | Status | Body / headers |
| --- | --- | --- |
| Unknown route, including /api/health/extra | 404 | `{"error":"Not found"}` |
| Non-GET method on /api/health | 405 | `Allow: GET`; `{"error":"Method not allowed"}` |
| HEAD on /api/health | 405 | `Allow: GET`; empty body, following HTTP HEAD behavior |

## Adding a feature endpoint

Agree and record these before changing both repositories:

1. Method, exact path, and purpose.
2. Authentication/authorization requirements.
3. Request fields, types, required/optional values, and validation.
4. Success status and complete JSON example.
5. Error statuses and complete JSON examples.
6. Relevant rules for money, concurrent changes, secret-chat visibility, or files.
7. Matching client/server tasks and any compatibility impact.

Friends, wish lists, contributions, notifications, and chat endpoints are not implemented or specified by this migration. Their feature owners will add agreed contracts here.
