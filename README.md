# Purchase Request System - Lab 6 (budget check, correlation id, Docker, CI, freeze)

## Product
We build a purchase request tracking system. People track a purchase request as it moves through statuses on its way to ordering or cancellation.

- `RequestId` - surrogate id (UUID from `RequestId.newId()`), the primary key in the database.
- `BusinessKey` - the human number people see, for example `PR-19`. Unique in the database.

## Package diagram

```
  security                     client                      handler                         config
  SecurityConfig (chain,       HttpBudgetCheck (RestClient) RequestController (/api/v1)    Application, AppConfig
   JWT beans, dev users)       DownstreamClient (@Bean)    AuthController, MeController    RequestService
  TokenService (issues JWT)    DownstreamProperties        CorrelationFilter (first)       (@Service, @Transactional,
  JwtProperties (app.jwt)                                  RequestResponse, TokenResponse    @PreAuthorize on approve)
       \                             \                     ErrorResponse, ApiExceptionHandler      |
        \                             \                    SecurityErrorHandlers (401/403)   persistence
         \                             \                        /                      RequestEntity, RequestJpa
          \                             \                      /                               |
                                             domain
              RequestId  BusinessKey  RequestStatus  RequestPolicy  PurchaseRequest
              Rule + TransitionRule + OnlyApprovedCanCancelRule
              BudgetCheck (outbound port)  DownstreamUnavailable  DownstreamRejected
              DuplicateRequest  RequestNotFound  TransitionForbidden
              (no Spring, no ResponseEntity, no jakarta.validation, no jakarta.persistence)
```

Arrows point inward. `domain` never imports `org.springframework`, `java.sql`, `jakarta.persistence` or `jakarta.validation`.
HTTP is an adapter in `handler`: the controller picks the status code, the service does the work, Jackson never sees the entity.
The entity is the row, not the domain: `RequestEntity` lives in `persistence` and never leaves it.

## Statuses
- `DRAFT`
- `APPROVED`
- `ORDERED`
- `REJECTED`
- `CANCELLED`

The same list is the `CHECK` constraint in `src/main/resources/db/migration/V1__create_purchase_request.sql`.

## Status table
| From | To | Allowed |
| --- | --- | --- |
| DRAFT | APPROVED | Allowed |
| DRAFT | REJECTED | Allowed |
| APPROVED | ORDERED | Allowed |
| APPROVED | CANCELLED | Allowed |
| DRAFT | ORDERED | Forbidden |
| DRAFT | CANCELLED | Forbidden |
| REJECTED | CANCELLED | Forbidden |

## Rules (behind the `Rule` interface)
- **TransitionRule** - implements the status table: only the listed transitions are allowed.
- **OnlyApprovedCanCancelRule** - stop-factor: only a request currently `APPROVED` can move to `CANCELLED`.

## Security (Lab 5)

Two roles. The locked action is **approve** (`DRAFT -> APPROVED`), the expensive move from the status table.

- **REQUESTER** (junior) creates and reads purchase requests.
- **APPROVER** (senior) does the same and may also approve.

### Rules table

The filter chain in `SecurityConfig` is this table, top to bottom. The first match wins, so the narrow approve rule sits above `/api/v1/**`.

| Action | REQUESTER | APPROVER | No token |
| --- | --- | --- | --- |
| `POST /api/v1/auth/login`, `POST /api/v1/auth/register` | anyone | anyone | allowed |
| `GET /actuator/health`, `GET /actuator/info` | anyone | anyone | allowed |
| Other `/actuator/**` (Lab 6) | 404 | 404 | 404 (not exposed) |
| Auth page: `/`, `/index.html`, `/app.css`, `/app.js` | anyone | anyone | allowed |
| springdoc: `/swagger-ui.html`, `/swagger-ui/**`, `/v3/api-docs/**` | anyone | anyone | allowed |
| Approve: `POST /api/v1/purchase-requests/{id}/approve` | **403** | yes (200) | 401 |
| `GET /api/me` | yes | yes | 401 |
| Create and read: `POST /api/v1/purchase-requests`, `GET /api/v1/purchase-requests/{id}` | yes | yes | 401 |
| Anything else | 403 | 403 | 401 |

`RequestService.approve` also carries `@PreAuthorize("hasRole('APPROVER')")`: the same role as the URL rule. A REQUESTER never reaches the service, and the row stays `DRAFT`. The actor in the log is `Authentication.getName()` (the token's `sub`), never a JSON field.

### Login and the token

```bash
curl -i -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"daniyar","password":"approver-dev"}'
# 200 {"accessToken":"eyJ...","tokenType":"Bearer","expiresIn":900}

curl -i -X POST http://localhost:8080/api/v1/purchase-requests/<uuid>/approve \
  -H "Authorization: Bearer <accessToken>"
```

- HS256, `iss: purchases`, `sub`, `iat`, `exp` (15 minutes), and `roles` without the `ROLE_` prefix (`["APPROVER"]`). No password and no personal data in the token.
- The decoder checks the signature, the expiry and the issuer. A token from another issuer (`helpdesk`) is 401.
- The `roles` claim becomes `ROLE_<role>` for `hasRole(...)`.

| Failure | Status | `code` | `message` |
| --- | --- | --- | --- |
| Unknown user, or wrong password | 401 | `UNAUTHENTICATED` | `bad username or password` |
| Blank username or password | 400 | `VALIDATION` | `username must not be blank` |
| No token, bad format, bad signature, expired, wrong issuer | 401 | `UNAUTHENTICATED` | `valid token required` |
| Role not allowed | 403 | `FORBIDDEN` | `not allowed for your role` |
| Approve a request that is `REJECTED`, `ORDERED` or `CANCELLED` | 409 | `TRANSITION_FORBIDDEN` | `purchase request cannot move from REJECTED to APPROVED` |
| Budget service timed out / 429 / 5xx (Lab 6) | 503 | `DOWNSTREAM` | `downstream unavailable` |
| Budget service answered another 4xx (Lab 6) | 422 | `DOWNSTREAM_REJECTED` | `downstream rejected the request` |

Since Lab 6 a second approve of an `APPROVED` row is **200** with the row as it is: the budget service is not called again.

401 and 403 come from the filters, so `SecurityErrorHandlers` writes the same `code`, `message`, `correlationId` body as the advice. CSRF is off, sessions are `STATELESS`, and there is no form login or HTTP Basic: the only credential is `Authorization: Bearer`.

### Dev users and the secret

| Username | Password | Role |
| --- | --- | --- |
| `aigerim` | `requester-dev` | REQUESTER |
| `daniyar` | `approver-dev` | APPROVER |

These users exist only on the `dev` profile (`InMemoryUserDetailsManager`), stored as BCrypt hashes via `PasswordEncoderFactories.createDelegatingPasswordEncoder()`. There is no `{noop}` and no user table. Prod ships no users.

| Profile | `app.jwt.secret` |
| --- | --- |
| `application.yaml` | none (only `app.jwt.issuer: purchases`) |
| `application-dev.yaml` | classroom value, 32+ characters |
| `application-prod.yaml` | `${CSS_JWT_SECRET}`, no default |

A secret shorter than 32 characters fails at startup (`JwtProperties`). `src/main/java` has no secret literal.

### The auth page

`http://localhost:8080/` is our own page: `src/main/resources/static/index.html`, `app.css` and `app.js`, plain HTML and JS with no library. It is served by the same Spring Boot process, so no CORS bean is needed.

1. Shows the product, the two roles and the two dev users (labelled dev-only).
2. Signs in with `POST /api/v1/auth/login`. A wrong password shows `401 UNAUTHENTICATED bad username or password`.
3. Keeps `accessToken` only in a JavaScript variable: not in `localStorage`, not in the URL, not on the page. It shows the user and role from `GET /api/me` and a 15-minute countdown.
4. Create and Read call the API with `Authorization: Bearer` and show the HTTP status and the status token.
5. Approve as `aigerim` shows **403 FORBIDDEN**, then re-reads the row: "status is still DRAFT". Approve as `daniyar` shows **200** and `APPROVED`.
6. Log out drops the variable. The next Read shows **401** `valid token required`.
7. Every call sends `X-Correlation-Id`. Errors show `code`, `message` and `correlationId`.

## REST API (Lab 4)

| Call | Success | Failures |
| --- | --- | --- |
| `POST /api/v1/purchase-requests` | **201** + `Location: /api/v1/purchase-requests/{id}` | 400 `VALIDATION`, 409 `DUPLICATE`, 415 `UNSUPPORTED` |
| `GET /api/v1/purchase-requests/{id}` | **200** | 400 `VALIDATION` (`id must be a UUID`), 404 `NOT_FOUND` |
| `POST /api/v1/purchase-requests/{id}/approve` (Lab 5, budget check in Lab 6) | **200** `APPROVED` | 401, 403, 404, 409 `TRANSITION_FORBIDDEN`, 422 `DOWNSTREAM_REJECTED`, 503 `DOWNSTREAM` |

Since Lab 5 every call here needs `Authorization: Bearer <token>`; without it the answer is 401.

The path id is the UUID. The business key (`PR-19`) stays in the body.

```bash
curl -i -X POST http://localhost:8080/api/v1/purchase-requests \
  -H 'Content-Type: application/json' \
  -d '{"businessKey":"PR-19","title":"Laptops for the lab"}'
```

Every failure body is only `code`, `message`, `correlationId`. The id is chosen once by `CorrelationFilter` (see Lab 6 below). No stack trace, no exception class, no entity on the wire.

A second POST of the same business key is **409** and the row count for that key stays **1** (the Lab 3 duplicate, now visible to the caller).

OpenAPI: `/swagger-ui.html` (UI) and `/v3/api-docs` (spec).

## Configuration and profiles

| File | Holds |
| --- | --- |
| `application.yaml` | shared: `ddl-auto: validate`, Flyway, error-leak settings, actuator exposure. No password. `spring.profiles.default: dev` |
| `application-dev.yaml` | laptop: PostgreSQL `localhost:5432/css`, `css`/`css`; `app.downstream.base-url: http://localhost:9090`, `timeout: 2s` |
| `application-prod.yaml` | env vars only: `CSS_DB_URL`, `CSS_DB_USER`, `CSS_DB_PASSWORD`, `CSS_JWT_SECRET`, `APP_DOWNSTREAM_BASEURL`; `timeout: 2s` |

`app.downstream` is bound by `@ConfigurationProperties` (`DownstreamProperties`) and builds the `RestClient` (Lab 6). Java has no URL literals. `server.port` is `${PORT:8080}`: a fallback is fine for a port, never for a password.

Production: `SPRING_PROFILES_ACTIVE=prod` plus the env vars.

## Actuator

Only `health` and `info` are exposed. `GET /actuator/health` is 200 `UP` without details. `env`, `beans`, `heapdump`, `metrics` and `shutdown` are not exposed: since Lab 6 the chain lets `/actuator/**` through, so they answer **404** (with or without a token) instead of 401/403.

## Downstream (Lab 6)

One call to another system: the **budget service**.

- **Call:** `POST {app.downstream.base-url}/budget/reservations` with `{"requestId": "<uuid>", "businessKey": "PR-19"}` (ids only, no title). Sent **once**, with `X-Correlation-Id`.
- **Kind:** a **required** call. It runs **before** the status change `DRAFT -> APPROVED`. Approve happens only if the budget service says yes.
- **On timeout: the action FAILS.** A timeout does **not** approve. The portal sees **503** `DOWNSTREAM` `downstream unavailable`, and the row stays **`DRAFT`**.

| | Required call (our column) |
| --- | --- |
| When | Before the status change (`DRAFT -> APPROVED`) |
| Timeout, connection refused, 429, 5xx | **503** `DOWNSTREAM`. Row unchanged: `DRAFT` |
| Other 4xx (400, 401, 404, 409...) | **422** `DOWNSTREAM_REJECTED`. Row unchanged: `DRAFT` |
| What we log | `correlationId=...` and `purchase request <uuid> not approved: downstream unavailable (...)` |
| Second time | The row is already `APPROVED`: the service returns it (200) and does **not** call the budget service again |

How it is built:

- Port `BudgetCheck` lives in `domain` (no Spring, no `java.net.http`). The two domain errors are `DownstreamUnavailable` ("try later") and `DownstreamRejected` ("we sent something they refuse"), both `RuntimeException`.
- Adapter `HttpBudgetCheck` lives in `client`. `RestClient` is built by `DownstreamClient.downstream(builder, DownstreamProperties)`: connect timeout and read timeout are both `app.downstream.timeout` (`2s` in dev). The `@Bean` uses Boot's `RestClient.Builder`, so the call is timed by Micrometer.
- `RestClientResponseException` (4xx/5xx) and `ResourceAccessException` (timeout, no status) are mapped inside the adapter. The service never sees a Spring type.
- **No retry.** The POST is attempted once. We have **no read to retry** (there is no GET to the budget service).
- `springdoc` lists **422** and **503** on the approve operation.

Tests that lock this column:

- `HttpBudgetCheckTest` (real socket, JDK `HttpServer` on `127.0.0.1`, no Spring): handler sleeps 1 s, client built with `Duration.ofMillis(200)` -> `DownstreamUnavailable`. A fast **503** -> `DownstreamUnavailable` and the server saw **1** request. A fast **400** -> `DownstreamRejected`, 1 request. The outbound POST carries the MDC correlation id.
- `RequestServiceTest`: unavailable and rejected both keep the row `DRAFT`, one call; a second approve does not call the budget again.
- `RequestApiIntegrationTest` (PostgreSQL): 503 `DOWNSTREAM` and 422 `DOWNSTREAM_REJECTED`, row still `DRAFT` in the database.

## Correlation id and signals (Lab 6)

`CorrelationFilter` runs at `Ordered.HIGHEST_PRECEDENCE`, before Spring Security. It chooses **one** id per request, echoes it in the `X-Correlation-Id` response header and puts it in MDC. The advice, the 401 entry point and the 403 handler all read it with `CorrelationFilter.correlation()`; nobody else mints an id (`missing` would mean the filter did not run).

- A clean caller header (non-blank, at most 64 characters, no whitespace) is kept. Otherwise one UUID is generated.
- The same value is in: the request header, the response header, the 400/401/403/422/503 body, the outbound POST, and the log line.
- Log pattern: `logging.pattern.level: "%5p correlationId=%X{correlationId:-}"`. Example line on a timeout:
  `INFO correlationId=pr-4421 ... purchase request 3f2c... not approved: downstream unavailable (downstream timeout or connection refused)`.
  The line has ids only: no title, no IIN, no password, no `Bearer` token.

Two signals ship: **logs** (with `correlationId=`) and **metrics** (in-process, from the observed `RestClient.Builder`). `GET /actuator/metrics` stays **404**: `exposure.include` is still `health,info`.

## Docker (Lab 6)

`Dockerfile` at the root: Maven builds the jar in the build stage (`-DskipTests`, the tests already ran in Actions); the run stage is `eclipse-temurin:21-jre-jammy` plus one `app.jar`, running as user `app` (uid 10001). No source, no Maven, no secret in the image. `.dockerignore` excludes `target`, `.git`, `.idea`, `.env`, `*.md`.

PostgreSQL runs on the host (`docker compose up -d` from `compose.yaml`). Inside the container `localhost` is the container itself, so the database is `host.docker.internal`.

```text
docker build -t purchase-requests:local .
docker run --rm -p 8080:8080 ^
  -e SPRING_PROFILES_ACTIVE=prod ^
  -e CSS_DB_URL=jdbc:postgresql://host.docker.internal:5432/css ^
  -e CSS_DB_USER=css ^
  -e CSS_DB_PASSWORD=css ^
  -e CSS_JWT_SECRET=<32+ characters, the dev secret is fine here> ^
  -e APP_DOWNSTREAM_BASEURL=http://host.docker.internal:9090 ^
  purchase-requests:local
```

(On macOS/Linux use `\` instead of `^`.) Proof on the laptop, no public host:

```text
GET http://localhost:8080/actuator/health
HTTP/1.1 200
{"status":"UP"}

GET http://localhost:8080/actuator/env
404
```

## CI (Lab 6)

`.github/workflows/ci.yml` runs `mvn -B -ntp verify` on every push and pull request, Temurin 21, against a `postgres:16` service (`css`/`css`, dev profile). A second job, `deploy`, runs only after `verify` is green and only on a push to `main`; a pull request stops at `verify`. It calls the Render deploy hook kept in the GitHub secret `RENDER_DEPLOY_HOOK` (not in the file, not in the log). Render auto-deploy is **off**, so this job is the only deploy.

Green verify run: <PASTE THE ACTIONS RUN URL HERE>

## Architecture

One **modular monolith**: one Spring Boot program, one PostgreSQL database. Modules (packages): `domain` (status machine, rules, ports), `persistence` (JPA + Flyway), `handler` (REST), `security` (JWT), `client` (budget service adapter), `config` (wiring, service). Arrows point inward to `domain`.

- External systems: PostgreSQL, the budget service (one required HTTP call before approve).
- Could become a service later: the budget check (`BudgetCheck` port + `client` adapter) is already behind an interface.
- No second service is split out for the defense.

## Public server (Render)

| What | Value |
| --- | --- |
| Frontend (same process, `/`) | `<PASTE https://....onrender.com/>` |
| API | same host, `/api/v1/...`; Swagger: `/swagger-ui.html` |
| Health | `<host>/actuator/health` -> 200 `UP`; `/actuator/env`, `/actuator/heapdump` -> 404 |
| Database created | `<PASTE DATE>` (PostgreSQL on Render; Flyway `V1` ran on first boot) |

The free web service sleeps after idle time: open `/actuator/health` first and wait for 200.

Environment variables on Render (values live only in the dashboard, never in git):

| Name | Meaning |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | `dev,prod` - `prod` overrides every setting of `dev`; `dev` only supplies the two classroom users (the page lists them as dev-only) |
| `CSS_DB_URL` | `jdbc:postgresql://<internal host>:5432/<db>` (no password in the URL) |
| `CSS_DB_USER` / `CSS_DB_PASSWORD` | from the Render database, not `css`/`css` |
| `CSS_JWT_SECRET` | random, 32+ characters |
| `APP_DOWNSTREAM_BASEURL` | `http://localhost:10000` (the demo budget stub below) |
| `APP_BUDGET_STUB_ENABLED` | `true` on the demo host only |

No real budget service exists on the public host, so `BudgetStubController` (off by default) answers `POST /budget/reservations` with 200 and the server calls itself. Approve still runs the real required call through `RestClient` before the status change.

## Registration

Anyone can create an account on the sign-in page (the tab **Create account**). This is an addition to Lab 5 that the course lecturer asked for: the Lab 5 text says "no user table", so a table for accounts exists only because of that request.

- `POST /api/v1/auth/register` with `{"username":"madina","password":"..."}` is open (no token), like login. **201** `{"username","role":"REQUESTER"}`, **400** `VALIDATION` (username 3 to 32 characters of `a-z 0-9 _`, password 8 to 72 characters), **409** `USERNAME_TAKEN`.
- There is no `role` field. Every new account is a **REQUESTER**. The table has `CHECK (role IN ('REQUESTER'))`, so a third role or an APPROVER by registration is impossible. The only APPROVER is the dev user `daniyar`.
- Flyway `V2__create_app_user.sql` creates `app_user` (`id uuid`, `username UNIQUE`, `password_hash`, `role`). `V1` is not edited.
- The password is stored only as a BCrypt hash (`{bcrypt}...`). It is never returned and never logged.
- Login looks for the user in order: the dev users (dev profile), then the database. A registered account gets the same 15-minute token with `roles: ["REQUESTER"]`.
- Tests: `RegisterControllerTest` (201, 400, 409, no role field), `AccountServiceTest` (hash only, duplicate keeps the first row), `RegistrationApiIntegrationTest` (PostgreSQL: register, log in, 403 on approve, count stays 1).

## Freeze

See `CHANGELOG.md`. After local health is 200 and Actions is green, only bug fixes (a failing test, a boot error from a missing env var), the README, the diagram and the CHANGELOG change until the week 15 defense.

## Database (Lab 3)

One table, `purchase_request`, written by hand in the Flyway migration
`src/main/resources/db/migration/V1__create_purchase_request.sql`:
surrogate `id uuid`, `business_key text NOT NULL UNIQUE`, `status text` with a `CHECK`.

- **Flyway** runs `V1` once on startup and records it in `flyway_schema_history`.
- **Hibernate** maps `RequestEntity` to that table with `ddl-auto: validate`: it checks the table, it never creates or changes it.
- A new column is a new file (`V2__...sql`). `V1` is never edited after it ran.

Local URL: `jdbc:postgresql://localhost:5432/css`, user `css`, password `css` (classroom default).

Start from an empty database (connected to `postgres`, not to `css`):

```sql
DROP DATABASE IF EXISTS css WITH (FORCE);
CREATE DATABASE css OWNER css;
```

Then `mvn -q verify`: Flyway creates the table, the tests clean rows with `DELETE FROM`, not `DROP TABLE`.

### Rollback by hand (psql)

```sql
BEGIN;
INSERT INTO purchase_request (id, business_key, status, title)
VALUES ('11111111-1111-1111-1111-111111111111', 'PR-19', 'DRAFT', 'Laptops');
INSERT INTO purchase_request (id, business_key, status, title)
VALUES ('22222222-2222-2222-2222-222222222222', 'PR-19', 'DRAFT', 'Laptops again');
-- ERROR: duplicate key value violates unique constraint
ROLLBACK;
SELECT count(*) FROM purchase_request WHERE business_key = 'PR-19';
-- 0
```

### Two transaction tests
- `secondStatementRollsBack` - `insertTwice("PR-19")` is one transaction; the second INSERT fails, everything rolls back, count is **0**.
- `secondRequestKeepsTheFirst` - two `register` calls, one transaction each; the first commits, the second throws `DuplicateRequest`, count is **1**.

## Run

```
mvn spring-boot:run
```

## Test

PostgreSQL must be running.

```
mvn -q verify
```
