# CLAUDE.md — publicbackend

This file provides context for AI-assisted development of the `publicbackend` project.

`{{BASE_PACKAGE}}` = `com.tarnvik.publicbackend.commuter`

## Session start

Before generating any Java code, read `src/main/resources/checkstyle.xml` to avoid style violations.

## Sensitive Files

**Never read any gitignored `src/main/resources/application-*.properties` file unless explicitly instructed.**
This currently means `application-local.properties` and `application-travel.properties`, and any future
sibling — the rule is the pattern, not the list, because a new profile file will not announce itself.

They contain real secrets: API keys (Anthropic, Samtrafiken, Pushover), database passwords, and OAuth
credentials. `application.properties` and `src/test/resources/application-test.properties` are tracked in git
and safe to read.

If instructed to read one, first warn that its contents will be visible in the conversation and may be
retained in Anthropic's systems, then wait for confirmation before proceeding.

To check what a profile configures without exposing values, read the *keys* only — e.g.
`grep -o '^[^=]*' src/main/resources/application-travel.properties` — or check which properties the code
expects via `application.properties`, which holds the same keys with `${ENV_VAR}` placeholders.

## Code Conventions

### Records vs classes
Use records only for types with **3 or fewer fields**. For 4+ fields, use `@Value` + `@Builder` instead —
positional constructors become unreadable at that size and named builder parameters make call sites
self-documenting.

## Project Overview

Personal Stockholm commuter dashboard backend. Handles Google OAuth2 authentication, user management (access requests, allowed users), settings persistence, and AI interpretation of SL deviation messages via the Claude API. Serves the developer and a few friends.

- **Backend:** Spring Boot 4.2.1 (Java 25)
- **Frontend:** React SPA on GitHub Pages at `https://sl.tarnvik.com`
- **Production hosting:** a Mac Mini at home, reached at `https://api2.tarnvik.com`
- **Database:** MySQL 8.x everywhere — `commuter_prod` in Docker on the Mini, `commuter` locally

Render.com and Supabase hosted the backend and its database until August 2026. Both are decommissioned and
nothing depends on them. They are still named in a few places below where they explain a decision that
outlived them; nowhere as a live target.

---

## Spring Boot 4 — Important Notes

This project uses **Spring Boot 4.0.x**, which introduced significant modularization
compared to Spring Boot 3.x. Many autoconfiguration classes moved to new packages and
new module-specific starters were introduced. Key differences to be aware of:

- Liquibase autoconfiguration is in `spring-boot-liquibase`, not bundled in the main starter.
  Both `spring-boot-liquibase` AND `org.liquibase:liquibase-core` are required.
- Spring Session JDBC autoconfiguration requires both `spring-boot-session-jdbc` AND
  `org.springframework.session:spring-session-jdbc`.
- The old `spring.autoconfigure.exclude` path for DataSource changed to:
  `org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration`
- Hibernate 7 is bundled — MySQL8Dialect was removed, use `MySQLDialect` or omit entirely
  (Hibernate 7 auto-detects).
- Jackson 3.x is used (tools.jackson groupId, not com.fasterxml.jackson).
- Spring Security 7 and Spring Framework 7 are included.
- `UrlBasedCorsConfigurationSource` uses `registerCorsConfiguration()` (not `registerCorsMapping()`).

When adding new dependencies, check if Spring Boot 4 has a dedicated `spring-boot-*` module
for autoconfiguration in addition to the underlying library dependency.

---

## Architecture

```
React (GitHub Pages, sl.tarnvik.com)
        ↓ HTTPS
Cloudflare (DNS + proxy, api2.tarnvik.com)
        ↓ HTTPS (Cloudflare origin certificate)
Caddy on the Mac Mini, :443
        ↓ plain HTTP, localhost only
Spring Boot, :8081, profile `production`
        ↓ JDBC
MySQL in Docker on the same machine (commuter_prod)
```

Only port 443 is open at the firewall; :8081 is never reachable from outside. Because Caddy terminates TLS
and forwards plain HTTP, `production` sets `server.request.header.forwarded.strategy=web-server` (before Spring
Boot 4.2: `server.forward-headers-strategy=native`) — without it Spring
builds the OAuth2 `redirect_uri` as `http://`, and Google rejects it.

Authentication flow:
1. Frontend calls `GET /api/auth/me` silently on load
2. If 401 → show login button
3. Login button navigates to `/oauth2/authorization/google`
4. Google redirects back to `/login/oauth2/code/google` (handled by Spring Security)
5. Email whitelist check in `AuthenticationSuccessHandler`
6. Session stored in MySQL via Spring Session JDBC
7. Browser holds `SESSION` cookie for subsequent requests

---

## Infrastructure

### Mac Mini (production)
- Spring Boot on :8081, profile `production`, started by `just start` — see Deployment below
- Cloudflare proxies `api2.tarnvik.com`; Caddy on :443 terminates TLS with a Cloudflare origin certificate
  and reverse-proxies to :8081
- GoDNS keeps the `api2` A record pointed at the home IP
- MySQL 8.x in Docker (container `mysql-mini`, schema `commuter_prod`), `--restart unless-stopped`, with
  Docker Desktop starting at login
- Health check `/ping`, monitored by UptimeRobot
- **The backend itself runs in a foreground terminal with no launchd service.** Deliberate: the Mini is
  stable and a manual restart after a power cut is acceptable here. MySQL is not left to the same treatment,
  so recovery is one manual step, not two.
- **Cloudflare gives up on a response after 100 seconds and returns 524.** That is the proxy abandoning the
  response, not the backend failing — the job continues. Relevant to any long-running admin endpoint.

Host-level specifics — Caddyfile, GoDNS config, certificate paths, firewall rules, Cloudflare account
details — are in `~/develop/repos/personal/home-infra-manual.md`, **outside every repository**: this
repository is public and the manual describes the home network, which the proxied `api2` record exists to
keep hidden. It lived here as the gitignored `commuter-infra-manual.md` until October 2026, when a second
project (`pbs`) came to share the Mini. Do not copy those details into this file.

### Local Development (MySQL)
- MySQL 8.x at `192.168.1.204:3306`, database: `commuter`
- Activated via Spring profile `local` (IntelliJ VM option: `-Dspring.profiles.active=local`)
- Local config in `application-local.properties` (gitignored)

---

## Environment Variables

### Production (`deployment/publicbackend.env` on the Mac Mini, gitignored, `chmod 600`)

Sourced by `start-publicbackend.sh`, so these resolve the `${DB_URL}`-style placeholders in
`application.properties`. The template with the real explanations is
`deployment/publicbackend.env.example`, which **is** committed.

| Variable | Description |
|---|---|
| `GOOGLE_CLIENT_ID` | Google OAuth2 client ID |
| `GOOGLE_CLIENT_SECRET` | Google OAuth2 client secret |
| `ALLOWED_EMAILS` | Comma-separated whitelist of allowed email addresses |
| `DB_URL` | `jdbc:mysql://192.168.1.204:3306/commuter_prod` |
| `DB_USERNAME` | MySQL user (`jesper`) |
| `DB_PASSWORD` | MySQL password |
| `FRONTEND_URL` | `https://sl.tarnvik.com` — single url, the OAuth2 redirect target |
| `ALLOWED_ORIGINS` | Comma-separated CORS allowlist; defaults to `FRONTEND_URL` alone |
| `ANTHROPIC_API_KEY` | API key for Claude AI deviation interpretation |
| `PUSHOVER_TOKEN_PUBLICBACKEND`, `PUSHOVER_GROUP_KEY` | Pushover, for error notifications and commute reports. **Not in this file** but in `~/.config/secrets/pushover.env`, one file per machine for every sender, which the start script and the dev profiles also read |
| `COMMUTE_MORNING_BUS_WINDOW`, `COMMUTE_MORNING_TRAIN_WINDOW`, `COMMUTE_AFTERNOON_TRAIN_WINDOW`, `COMMUTE_WALK_WINDOW` | When each vehicle is boarded, and when the walk home takes place, `HH:mm-HH:mm`, for the commute report. Optional: without them placeholder times are used. The real times stay out of git |
| `COMMUTE_MORNING_CRON`, `COMMUTE_RECHECK_CRON`, `COMMUTE_AFTERNOON_CRON`, `COMMUTE_WEEK_CRON` | When the commute reports and the weekly list of office days are sent: quoted Spring cron expressions, Stockholm time. Optional: the default `-` is off. An empty value stops the startup |
| `COMMUTE_CALENDAR_URL` | The public link to the iCloud calendar that marks the office days. **It works as a password.** Optional: without it the schedules decide alone |
| `COMMUTE_CALENDAR_MARKER` | The title of the events that mark an office day. Needed when there is a link: without it the calendar counts as unreadable |
| `JAVA_OPTS` | Heap and JVM flags, default `-Xmx2g` |

**`FRONTEND_URL` and `ALLOWED_ORIGINS` must both name the deployed origin, and they fail differently.**
This broke the cutover twice. A wrong `FRONTEND_URL` lands the user on the wrong host after an otherwise
successful login. A wrong `ALLOWED_ORIGINS` gives *every* API call a bare `403 Invalid CORS request` from
Spring's `CorsFilter`, which runs ahead of the security chain — nothing reaches a controller, so the backend
reads as dead rather than misconfigured. A CORS error is not evidence that `FRONTEND_URL` is wrong.

It also hides from local testing, because `localhost:5173` is on the allowlist — a passing `npm run dev`
proves nothing about the deployed origin. Verify that one directly (200 = allowed, 403 = not):

```bash
curl -s -o /dev/null -w '%{http_code}\n' -X OPTIONS https://api2.tarnvik.com/api/auth/me \
  -H 'Origin: https://sl.tarnvik.com' -H 'Access-Control-Request-Method: GET'
```

### Local (`application-local.properties`, never committed)
```properties
server.port=8080
spring.security.oauth2.client.registration.google.client-id=<value>
spring.security.oauth2.client.registration.google.client-secret=<value>
spring.datasource.url=jdbc:mysql://192.168.1.204:3306/commuter
spring.datasource.username=jesper
spring.datasource.password=<value>
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver
app.allowed-emails=<comma separated emails>
app.frontend-url=http://localhost:5173
anthropic.api-key=<value>
```

---

## Key Dependencies (pom.xml)

```xml
<!-- Core -->
spring-boot-starter-data-jpa
spring-boot-starter-security
spring-boot-starter-security-oauth2-client
spring-boot-starter-webmvc
spring-boot-starter-validation
lombok
org.mapstruct:mapstruct

<!-- Database -->
spring-boot-liquibase                          <!-- SB4 autoconfiguration module -->
org.liquibase:liquibase-core                   <!-- Liquibase classes -->
com.mysql:mysql-connector-j (runtime)
com.h2database:h2 (runtime, test profile)

<!-- Session -->
spring-boot-session-jdbc                       <!-- SB4 autoconfiguration module -->
org.springframework.session:spring-session-jdbc

<!-- AI -->
com.anthropic:anthropic-java
```

**No PostgreSQL driver.** It was dropped in August 2026 with Supabase — production and local are both
MySQL, tests are H2. The `dbms="postgresql"` changesets still in the changelog are unaffected: Liquibase
filters them by the connected database before any driver is consulted. Restoring Postgres support would
mean adding the driver back, not editing the changelog. See "Row Level Security" under Database
development for why those changesets stay.

---

## Database Schema Management (Liquibase)

Changelogs live in `src/main/resources/db/changelog/`:
```
db/
  changelog/
    db.changelog-master.xml      ← master file, includes all changesets
    changes/
      001-create-sessions-table.xml
      002-fix-session-attributes-bytes.xml
      ...
```

**Important:** Changeset 001 created the session tables with `BLOB` type which mapped to
`OID` in PostgreSQL (wrong). Changeset 002 (PostgreSQL only, `dbms="postgresql"`) drops
and recreates the tables with correct `BYTEA` type. MySQL uses `LONGBLOB` from `BLOB`
and works correctly — which is the path every environment now takes, since nothing runs
PostgreSQL any more. Changeset 002 is effectively dead code, kept because changesets are
never modified or removed.

When adding new changesets:
- Never modify existing changesets — always add new ones
- Use `dbms="postgresql"` or `dbms="mysql"` attributes when SQL differs between databases
- Use Liquibase abstract types (`BLOB`, `CLOB`, `BOOLEAN` etc.) for cross-database compatibility
- Increment the changeset ID sequentially (003, 004, ...)
- `spring.jpa.hibernate.ddl-auto=none` — Liquibase owns the schema, Hibernate does not

---

## Spring Session JDBC

Sessions are stored in MySQL rather than in memory, so they survive a restart —
users do not need to re-login after a redeploy.

Tables: `spring_session` and `spring_session_attributes`
Cookie name: `SESSION` (not `JSESSIONID`)
Config: `spring.session.jdbc.initialize-schema=never` — Liquibase creates the tables

---

## Security Configuration

- Google OAuth2 login via Spring Security
- Email whitelist enforced in `AuthenticationSuccessHandler` (not via roles/authorities)
- `/ping` and `/api/public/**` are public
- `/api/auth/me` is permitAll but returns 401 when unauthenticated (no auto-redirect)
- All `/api/**` paths return 401 for unauthenticated requests instead of redirecting to OAuth2 login (configured via `exceptionHandling().defaultAuthenticationEntryPointFor()` with `PathPatternRequestMatcher`)
- `/api/protected/**` requires authentication
- CSRF disabled (SPA + CORS provides equivalent protection)
- CORS configured for `${ALLOWED_ORIGINS}`, credentials allowed. Deliberately separate from
  `app.frontend-url`: that one is a *single* url because it is the OAuth2 redirect target, while CORS has
  to admit *several* origins at once — the deployed frontend plus a dev server pointed at the same backend.
  Defaults to `app.frontend-url`, so profiles that set only the latter are unaffected.
  `SecurityConfig.parseAllowedOrigins()` trims each entry and rejects an empty list at startup: Spring's
  `CorsFilter` runs ahead of the security chain, so a bad allowlist surfaces as a bare
  `403 Invalid CORS request` on *every* endpoint, which reads like a dead backend rather than a config
  error. Covered by `CorsAllowedOriginsTest`
- Logout at `POST /api/auth/logout` — invalidates session, clears cookie, redirects to `/ping`

---

## API Endpoints

| Method | Path | Auth | Description |
|---|---|---|---|
| GET | `/ping` | Public | Health check, returns "ok" |
| POST | `/api/public/access-request` | Public | Submit an access request |
| GET | `/api/public/version` | Public | Running backend version, for the frontend's about dialog. `"unknown"` when the build has no `build-info` |
| GET | `/api/auth/me` | Optional | Returns user info (with settings) or 401 |
| POST | `/api/auth/logout` | Optional | Clears session and cookie |
| GET | `/api/protected/gtfs/route-groups` | User | List selectable monitored route groups (transportMode, routeGroup, displayName, `lines`) |
| GET | `/api/protected/gtfs/status` | User | GTFS data availability: `date`, `status` (enum name), `staticDataAvailable` (derived from in-memory dataset) |
| GET | `/api/protected/gtfs/route-group-stops` | User | Every stop of every route group, for the favourite stop picker. Empty when the GTFS dataset is not loaded |
| GET | `/api/protected/gtfs/resolve-trip` | User | Finds the live vehicle behind one SL departure row, so a click on it can open the schematic with that vehicle selected. Params are a content key, not an id: `transportMode`, `routeGroup`, `line`, `stopAreaId`, `stopAreaName`, `scheduled`, `destination`. Always 200 — `outcome` is `MATCHED`, `NO_MATCH`, `AMBIGUOUS` or `NO_LIVE_DATA`, and only the first carries `tripId`/`vehicleId` |
| GET | `/api/protected/gtfs/route-data` | User | Live data for one route group. Params: `transportMode`, `routeGroup`, `focused` (forced true for `onlyFocused` groups). Returns `RouteDataResponse`: `status`, `liveTrip` (the stop chain, cropped when focused, sent once), `vehicles` rebased onto it — each with `stopPredictions` for the stops still ahead of it, a nullable `delaySeconds` with the `delaySource` that produced it, and `observedAt` — and `focus` (truncation flags + approaching counts). **A null `delaySeconds` is not a zero**: zero is a measurement, null is the absence of one |
| PUT | `/api/protected/settings` | User | Save stop point settings and favourite stops. `favouriteStops` null means unchanged, `[]` clears |
| PUT | `/api/protected/settings/favourite-stops` | User | Save the favourite stops alone, from a tap on a stop in the live traffic schematic. `favouriteStops` is `@NotNull` here — unlike on `/settings`, every caller of this endpoint is new. Separate from `/settings` because the live view does not own the stop point and must not echo it back |
| PUT | `/api/protected/settings/live-traffic-view` | User | Remember the live traffic view's route group and focus switch. `focused` null means unchanged — sent by groups whose switch is locked. Separate from `/settings` so the two cannot overwrite each other's columns |
| DELETE | `/api/protected/account` | User | Delete own account (cascade removes all data, invalidates session). Returns 409 if last admin. |
| POST | `/api/protected/deviations/interpret` | User | Interpret a list of deviation texts via Claude AI |
| POST | `/api/protected/deviations/{id}/hide` | User | Hide a deviation by its DB id |
| DELETE | `/api/protected/deviations/hidden` | User | Clear all hidden deviations for the current user |
| POST | `/api/protected/routes` | User | Create a shared route link; returns `{ id }`. Increments `ROUTES_SHARED` stat. |
| GET | `/api/admin/access-requests/count` | Admin | Count pending access requests |
| GET | `/api/admin/access-requests` | Admin | List pending access requests |
| POST | `/api/admin/access-requests/{id}/approve` | Admin | Approve an access request |
| DELETE | `/api/admin/access-requests/{id}` | Admin | Reject/delete an access request |
| GET | `/api/admin/users` | Admin | List allowed users |
| DELETE | `/api/admin/users/{id}` | Admin | Delete an allowed user |
| GET | `/api/admin/statistics` | Admin | Usage statistics (`routesShared`, `aiInterpretationQueries`, `userCount`) |
| GET | `/api/admin/commute` | Admin | Whether a commute looks like going smoothly. Param `leg`: `MORNING` or `AFTERNOON`. Returns `verdict` (`GREEN`, `YELLOW`, `RED`, or `UNKNOWN` when there is too little data) and everything behind it: `bus` (null in the afternoon) and `train` with reasons, gaps and every trip, `metro` and, in the afternoon, `weather` from SMHI for information only. Rules and limits are in `CommuteRules` |
| POST | `/api/admin/commute/send` | Admin | Makes a commute report, sends it as a real push and saves it as `MANUAL`. Param `leg`. Returns the message (`title`, `text`) and `sent`, whether Pushover accepted it. Always 200, and an unknown verdict is not retried, unlike for the scheduled reports, since Cloudflare gives up after 100 s |
| POST | `/api/admin/commute/office-days/send` | Admin | Sends the weekly push with the coming week's office days now. Returns the message and `sent`, as above |
| GET | `/api/admin/commute/reports` | Admin | The saved commute reports, newest first, without their numbers. Param `days` (default 10, 1-365) counts calendar days including today. `createdAt` is epoch seconds |
| GET | `/api/admin/commute/reports/{id}` | Admin | One saved report: `summary` as in the list, and `report` in the same form as `GET /api/admin/commute`. `report` is null when the saved JSON can't be read |
| PUT | `/api/admin/commute/reports/{id}/feedback` | Admin | How the trip turned out compared with the report: `AS_EXPECTED`, `BETTER`, `WORSE`, or null to take it back |
| GET | `/api/public/routes/{id}` | Public | Fetch a shared route by ID; returns `{ routeData }` (serialized Journey JSON) |

---

## Scheduled Jobs

Live in `{{BASE_PACKAGE}}.port.incoming.scheduled`. **This table is the complete list** — keep it that
way when adding a job. It was incomplete once, and the missing `SharedRouteCleanupJob` led to a
`shared_route` row count being read as migration data loss when it was just the retention window.

| Class | Schedule | What it does |
|---|---|---|
| `PendingUserCleanupJob` | `0 0 0 * * *` | Deletes `pending_user` rows older than 7 days (users who failed OAuth2 login and never requested access) |
| `DeviationInterpretationCleanupJob` | `0 0 0 * * *` | Archives `deviation_interpretations` rows older than 28 days to `deviation_history`, then deletes them along with their `deviation_interpretation_errors` rows |
| `SharedRouteCleanupJob` | `0 0 0 * * *` | Deletes `shared_route` rows older than 1 day. Share links are deliberately short-lived — a journey is stale within hours. Note the `ROUTES_SHARED` statistic is an all-time creation counter and never decremented, so it will always exceed the row count; the two are not comparable |
| `GtfsDownloadJob` | `0 0 5 * * *` (Europe/Stockholm) + `ApplicationReadyEvent` | Runs the GTFS pipeline. A second method at `0 0 0 * * *` prunes old `gtfs_download_log` entries. `@Profile("!test")` |
| `JvmMemoryMonitorJob` | every 10 min (`fixedRate`) | Logs heap, non-heap and old-gen — see I1 in the frontend `CLAUDE.md` for what the numbers meant on Render |
| `DashboardRefreshJob` | `0 0 * * * *` | Repaints the terminal dashboard hourly. The only clock in that feature — see the Terminal dashboard section |
| `HeartbeatJob` | every 15 min (`fixedRate`), first at startup | Logs the fixed line `Heartbeat` — see Heartbeat below |
| `CommuteReportJob` | `COMMUTE_MORNING_CRON`, `COMMUTE_RECHECK_CRON`, `COMMUTE_AFTERNOON_CRON`, `COMMUTE_WEEK_CRON` (Europe/Stockholm), all off by default | Sends the commute reports as pushes on office days and saves them in `commute_report`. The weekly one tells which office days the calendar has for the coming week, and is not saved. The recheck is always saved, but sent only if the verdict for the bus or the train differs from the latest report sent that day (`MANUAL` ignored) or if none was sent. Can hold its thread for a few minutes, since an unknown bus or train is retried twice |

`spring.task.scheduling.pool.size=3`: the memory monitor, the dashboard refresh and the heartbeat must
be able to run while the GTFS pipeline holds a thread for a long stretch. All three are instant.
`CommuteReportJob` is the other one that can hold a thread, for a few minutes when it has to retry.

### Heartbeat

`HeartbeatJob` logs `Heartbeat` at INFO every 15 minutes, through the normal logger and so into
`publicbackend.log`. Alloy on the Mini reads that file into Loki as `service="sl-dashboard"`, and the
Grafana *Health* dashboard and alert rules (scripts repo, `observability/`) treat a missing heartbeat as
"down or stuck": this backend can be quiet for hours, so silence alone proves nothing. Keep the text exactly
`Heartbeat`, and keep it on the normal logger and appender, never a separate one: the point is that it
proves the whole chain (app → file → Alloy → Loki) and that the scheduler still gets a thread.

---

## Commute Report

A push before each leg of the administrator's commute, saying whether it looks like going smoothly. Messages are in
Swedish. `CommuteReportService` makes, sends and saves it; `CommuteService` gathers the traffic and the weather;
`CommuteRules` decides; `CommuteMessageUtil` words it.

- **Rules decide the verdict**: `GREEN` < `UNKNOWN` < `YELLOW` < `RED`, and the worst of the bus and the train counts.
  The metro and the weather are information only and never change it.
- **Trains are judged by the gaps between them, buses by punctuality.** A train is taken whenever one comes, so a line
  where every train is ten minutes late at even intervals is green. The limits are first guesses, all in `CommuteRules`.
- **Silence means that something is broken.** A failure to make the report is itself sent as a push, and a failed lookup
  or save never stops one. The only deliberate silences are a day that is not an office day,
  and a recheck where neither the bus nor the train has a new verdict.
- **Office days come from an iCloud calendar** used for nothing else, read through its public link before every scheduled
  report (`OfficeCalendarProvider`, `OfficeCalendarUtil`, `OfficeDayService`). `MANUAL` reports never ask it.
  - **Unreadable is never "no".** The report is then sent on every day the schedules cover, with a line that says why. For the
    same reason one event that can't be understood makes the whole calendar unreadable: skipping it would look like a day at home.
  - **The link must never reach the log**, which is copied to Loki. Spring and the JDK put the address in their exception
    messages, so around the calendar only exception types and status codes are logged, never messages or stack traces.
  - **Repeating events are not supported**, only their first occurrence counts. The weekly push warns about them, and about
    events with another title. It exists because a week at home and a week nobody entered look the same.
- **An unknown bus or train is retried** twice, a minute apart, since a cold or failed realtime fetch is usually over by
  then. Not for `MANUAL` reports, where somebody is waiting.
- **The weather** is SMHI's hourly forecast for Sundbyberg, for the walk home, so only in the afternoon. SMHI being down
  costs one line of the message and nothing else.
- **`commute_report` keeps every report**, with the full numbers as JSON in `details`, so that the limits can be tuned
  against what happened. Exceptions: a report that could not be made, and one whose saving failed (logged).
- **Old rows are read by newer code.** Fields and enum values that are unknown are ignored and missing ones are empty, so
  `CommuteReport` can change freely, but a renamed field is lost from the old rows. `feedback` says how the trip turned out.
- **The push links to the frontend's `/#/admin/commute`**, not to one report, since it goes out before the row is saved.
- **Known weak spots:** one train that does not report can give a false yellow at 15-minute intervals; an outage of
  only the 117's data looks like a red bus; extra trips (`ADDED` in the feed) are not seen.
- **No real travel times in git**, neither windows nor schedules, and neither the calendar's link nor its marker. They are
  set in `publicbackend.env`.

---

## AI Deviation Interpretation

Deviation texts from the frontend are interpreted by Claude AI and cached in the database.

**Flow:**
1. Frontend POSTs a list of deviation texts to `/api/protected/deviations/interpret`
2. Each text is SHA-256 hashed and looked up in `deviation_interpretations`
3. Cache hit with no error → use existing result
4. Cache miss or AI error → call Claude API (concurrently via virtual threads)
5. Result returned: DB id, importance (`LOW`/`MEDIUM`/`HIGH`/`UNKNOWN`), and action

**Actions returned:**
- `SHOWN` — display normally
- `HIDDEN_ACCESSIBILITY` — deviation only concerns accessibility (elevators, escalators)
- `HIDDEN_BY_USER` — user previously hid this deviation
- `UNKNOWN` — AI interpretation failed

**Error handling:** Repeated failures for the same hash are tracked in `deviation_interpretation_errors`. After 5 failures the hash is locked for 24 hours and a Pushover notification is sent.

**Concurrency:** A `ConcurrentHashMap<String, CompletableFuture<DeviationInterpretation>>` keyed by hash ensures only one Claude call per unique deviation text even under concurrent requests.

**`AllowedUser` injection:** Controllers receive `AllowedUser` as a method parameter resolved by `AllowedUserArgumentResolver` (registered in `WebMvcConfig`). It looks up the user by email from the `OAuth2User` principal and throws 401 if not found.

**Prefer `AllowedUser` over email strings in services:** When a controller already has an `AllowedUser` parameter, pass it directly to service methods rather than extracting the email and re-looking up the user inside the service. This avoids redundant DB lookups and removes the need for services to validate that the user exists — the resolver already guarantees that. Service methods that operate on behalf of the current user should accept `AllowedUser`, not `String email`.

---

## Integration Tests

Tests use `@SpringBootTest` + `@AutoConfigureMockMvc` + `@ActiveProfiles("test")` with an H2 in-memory database. Liquibase runs all changesets on startup, including seed data.

**Seeded users in H2:** Changeset 004 inserts `jtarnvik@gmail.com` and `htarnvik@gmail.com` into `allowed_user`. Changeset 008 sets `jtarnvik@gmail.com` to role `ADMIN`. Tests that check admin counts or need a clean user state must account for this — use a `@BeforeEach` to temporarily demote pre-existing admins and restore them in `@AfterEach`. See `DeleteAccountTest` for the pattern.

**OAuth2 principal:** Endpoints that use `AllowedUserArgumentResolver` (i.e. receive `AllowedUser` as a controller parameter) require a real `OAuth2User` principal — `@WithMockUser` is insufficient. Use `oauth2Login().attributes(attrs -> attrs.put("email", email))` as a MockMvc post-processor.

---

## Local Development

1. Ensure MySQL is running at `192.168.1.204:3306` with database `commuter`
2. Ensure `application-local.properties` exists with correct values (see above)
3. Run with IntelliJ using VM option: `-Dspring.profiles.active=local`
4. OAuth2 redirect URI for local: `http://localhost:8080/login/oauth2/code/google`
5. Frontend dev server expected at `http://localhost:5173`

## Deployment

The Mac Mini is the only deployment target. Work happens on `main`; the `local_host` branch that carried
the move existed only while Render still built `main`, and was merged and deleted in August 2026.

**Nothing deploys on push.** There is no CI in this repository — no `.github/workflows` at all — so pushing
`main` publishes nothing. Deployment is the tag-driven `just` flow below, run by hand on the Mini. This is
the opposite of the frontend, where pushing `main` *is* the deploy, and the two are easy to confuse.

**There is no container build.** `Dockerfile` and `.dockerignore` were Render's build mechanism and were
deleted in August 2026 — the justfile never mentioned Docker, and `just build` shells out to plain `mvn`.
Nothing in the project is containerised any more; the only Docker on the Mini is the MySQL container, which
is infrastructure rather than part of this build. The JVM tuning that used to live in the `ENTRYPOINT`
(`-XX:MaxRAMPercentage=50.0`, sized for Render's 512MB) went with it — heap is now `JAVA_OPTS` in
`deployment/publicbackend.env`.

### Mac Mini (`just`)

Tag-driven: bump and tag on the dev machine, then pull/build/start on the Mini. The Mini keeps its
own clone (e.g. `~/develop/production/publicbackend`) that only ever sits on a tag. Mirrors the
`cl-media` setup.

**1. Bump the version (dev machine), from the repo root:**
```bash
./change-version.sh <version>      # e.g. 1.0.0 — no leading "v"
```
`mvn versions:set` → regenerates `build.just` via `mvn process-resources` → `mvn versions:commit` →
`git add pom.xml build.just` → commit → `git tag -a v<version>`. It does **not** push; it copies the
push command to the clipboard.

**2. Push the commit *and* the tag** — the Mini keys off the tag, not the commit:
```bash
git push && git push origin v<version>
```

**Prerequisites on the Mini:** `just`, Maven, **JDK 25** (the LTS — deliberately not 24, which is
end-of-life), and the `mysql-mini` container running with the `commuter_prod` schema and the user named
in `DB_URL`. `just build` shells out to plain `mvn`/`java`, so whichever JDK the shell resolves is the one
that builds — with several installed, 25 has to win or the `--release 25` compile fails.

**First time only, on the Mini:** `just pull` is `fetch` + `checkout`, so the clone has to exist
first, and the secrets file is never in git:
```bash
git clone git@github.com:jtarnvik/publicbackend.git
cd publicbackend
cp deployment/publicbackend.env.example deployment/publicbackend.env
chmod 600 deployment/publicbackend.env      # then fill in the real values
```
The env file survives later `just pull`/`just build` runs — it is gitignored, so `checkout` leaves
it alone, and `prepare_release` only wipes `deployment/bin`.

**3. On the Mac Mini, from the repo root:**
```bash
just pull     # git fetch --tags, checkout the highest version tag (sort -version:refname)
just build    # build_release (mvn verify → release/) + prepare_release (→ deployment/bin)
just start    # foreground; deployment/bin/start-publicbackend.sh
```
Verify with `curl localhost:8081/ping` → `ok`. That checks the app only; to confirm the whole chain
(Cloudflare → Caddy → Boot) use `curl https://api2.tarnvik.com/ping` from off the machine, and the CORS
preflight curl under Environment Variables to confirm the deployed origin is admitted.
`just doit` chains all three. It re-invokes `just` per step on purpose: `pull` rewrites the justfiles
and `just` parses them once at startup, so a single-process chain would build the newly checked-out
source using the *previous* version's jar name.

**Generated file:** `build.just` is produced from `build.just.template` by the `maven-antrun-plugin`
(execution `generate-justfile`, bound to `process-resources`), substituting `@project.version@`.
Edit the template, never `build.just`. It is **committed** deliberately — the Mini checks out a tag
and builds immediately, so the jar name for that version must already be in the tag. The antrun copy
is `failonerror="false"` — originally because the Docker build context copied only `pom.xml` and `src/`, so
the template was absent there. That context is gone with the Dockerfile, and the template is now always
present, so the flag no longer protects anything and lets a genuinely failed copy pass silently. It is left
as-is only because `change-version.sh` checks the output exists straight after; tightening it to
`failonerror="true"` would be a small improvement.

**Secrets** live in `deployment/publicbackend.env` on the Mini only (gitignored, `chmod 600`), copied
from the committed `deployment/publicbackend.env.example`. `start-publicbackend.sh` sources it, so plain
environment variables resolve the `${DB_URL}`-style placeholders in `application.properties`. The variable
*names* are inherited from the Render era and were kept on purpose, so `application.properties` needed no
change when the host did. Heap is `JAVA_OPTS` from that file (default `-Xmx2g`).

**Run directory** is `deployment/bin`, not `target/` — `mvn clean` must not be able to delete the jar
out from under a running instance. `deployment/bin`, `deployment/logs`, `deployment/*.env` and
`release/` are gitignored.

### Profiles

Four profiles, and every one of them is named. There is no unprofiled mode.

| Profile | Where | Properties file | Tracked in git |
|---|---|---|---|
| `production` | Mac Mini deployment, set by `start-publicbackend.sh` | `application-production.properties` | yes |
| `local` | Development on the dev machine | `application-local.properties` | no (secrets) |
| `travel` | Development away from the home network | `application-travel.properties` | no (secrets) |
| `test` | Integration tests (`@ActiveProfiles("test")`) | `src/test/resources/application-test.properties` | yes |

*Why `production` is explicit rather than "no profile active"* (which is what it was until the
terminal dashboard work): deployment-only behaviour then gates **positively** — `@Profile("production")`,
`<springProfile name="production">`. The alternative was `!local & !travel & !test`, a negation that
every future development profile would have to be added to, in Java annotations and in
`logback-spring.xml`, forever — and which is *true* under the integration tests, so anything gated
that way would try to start during a test run.

`server.port` deliberately stays at **8081** in `application.properties` rather than moving into
`application-production.properties`: it is the default so that a deployment accidentally started
without the profile still binds the deployed port instead of silently falling back to Boot's 8080.
`application-local.properties` overrides it to 8080 so development keeps the OAuth2 redirect URI
already registered with Google.

### Logging

`logback-spring.xml` imports Spring Boot's own `defaults.xml` / `console-appender.xml` /
`file-appender.xml` rather than restating patterns and rolling policy. Under `production` both
CONSOLE and FILE are attached; under every other profile, CONSOLE only.

The file path and rolling limits are properties, not XML: `logging.file.name` in
`application-production.properties` resolves `${FOLDER_BASE}/logs/publicbackend.log`, where
`FOLDER_BASE` is exported by `start-publicbackend.sh`. That is the same path `just logs` tails.
Setting `logging.file.name` is also what *activates* the FILE appender, since Boot's
`file-appender.xml` reads the `LOG_FILE` derived from it.

The start script does **not** pipe through `tee` — logback owns the file. Piping would make stdout
a pipe rather than a TTY, and the terminal dashboard needs a real terminal to detect a usable
screen. The CONSOLE appender is declared explicitly (rather than left to Boot's programmatic
default) so the dashboard can detach it by a name this project owns when it takes over the screen.

### Terminal dashboard

Under `production` the backend draws a status board on the terminal it was started from, in
`{{BASE_PACKAGE}}.port.outgoing.terminal` (jline). Modelled on the `overlord` project's dashboard,
with the notification mechanism rebuilt on Spring events.

**One thread owns the screen.** Every terminal write happens on a single virtual render thread.
Event listeners and the WINCH handler never draw — they set a flag and wake it via a capacity-1
queue, so a burst of events collapses into one repaint. This is not a poll loop: the thread blocks
on `take()` and consumes nothing while idle. The reason it exists rather than `@Async` listeners is
`printAt`, which addresses the cursor and then writes as two calls — two threads interleaving those
pairs would print each other's text at each other's coordinates.

**Event-driven, with one clock.** Listeners are synchronous and do no I/O, so they cannot block the
publisher (an HTTP request thread for user activity, the poll-loop virtual thread for realtime
state).

| Event | Published by | Listener phase |
|---|---|---|
| `RealtimePollingStateChangedEvent` | `GtfsRealtimeService.GtfsRealtimeCache` start/stop | `@EventListener` (no transaction) |
| `UserActivityEvent` | `AllowedUserService.recordLogin()` | `@TransactionalEventListener(AFTER_COMMIT)` — the repaint recounts, and inside the transaction that count could read pre-commit state |

`DashboardRefreshJob` covers the one thing no event can: a user leaves the 14-day active window
because time passed, and nothing runs at that moment to say so.

**Items** live in `…/terminal/items`, are ordinary `@Component`s ordered by `@Order`, and are
assigned a start row by `DashboardService` from each item's `rowCount()` — inserting one never
requires editing its neighbours. `refresh()` is for expensive state (a query) and runs only on
data events; `redraw()` also runs on a bare resize and must stay cheap. Current items: `VersionItem`
(`BuildProperties`), `RealtimePollingItem`, `ActiveUsersItem`. `VersionItem`'s blue heading is padded to
the terminal's width on every draw, so it spans the window and follows a resize — the same on pbs's
and overlord's boards (2026-10-30).

**Console logging is detached** once the board is up, by removing the `CONSOLE` appender named in
`logback-spring.xml`. It stays attached through startup on purpose: a deployment that fails before
`ApplicationReadyEvent` still prints diagnostics to the terminal, and since the board lives in the
alternate screen buffer that output is still there after exit.

**Shutdown needs two paths, and both were verified rather than assumed.**

*A SIGINT handler is mandatory.* Building a jline **system** terminal installs native signal
handlers, and those take SIGINT away from the JVM. Measured: without a handler, Ctrl-C kills the
process with no shutdown hook, no bean destruction and no terminal restore, leaving the shell on
the alternate screen with an invisible cursor — needing a manual `reset`. `DashboardService`
therefore handles `Signal.INT` and closes the context explicitly. SIGTERM is unaffected and still
goes through Spring's shutdown hook, so both routes end in `@PreDestroy`.

*The restore is written to `System.out`, not through the jline terminal.* By the time bean
destruction runs the terminal can already be closed, and writing through it throws "Terminal has
been closed". The escape sequence is resolved from terminfo at startup — while the terminal is
definitely open — and replayed at shutdown, with xterm-family fallbacks if terminfo has no entry.

If the terminal is not usable — stdout piped or redirected, type `dumb`, zero columns — the board
disables itself, logs why, and leaves console logging alone.

### Version at runtime

The `build-info` goal of `spring-boot-maven-plugin` generates `META-INF/build-info.properties`,
which Boot auto-configures into a `BuildProperties` bean — inject it to read the running version.
Preferred over a filtered `version.properties`: no resource-filtering configuration, and it cannot
drift out of step with the pom.

The GTFS in-memory dataset used to be gated on the `local` profile — a mitigation for Render's 512MB cap,
and the reason live traffic never worked in production there. The gate is gone; the dataset now loads under
every profile, including `test`. See I5 in the frontend `CLAUDE.md`. One lesson from it is worth keeping:
the gate sat inside `rebuildDataset()`, so it suppressed the in-memory load but never the nightly download
or parse, which went on costing Samtrafiken quota to the end. Gate the work, not where the result is stored.

## Database development

### Row Level Security — retired rule. Do not add new RLS statements.

There used to be a rule that every changeset creating a table must also carry
`<sql dbms="postgresql">ALTER TABLE &lt;name&gt; ENABLE ROW LEVEL SECURITY;</sql>`. **That rule is retired.**
MySQL is the only database as of August 2026, MySQL has no row level security, and the project is not
Postgres-portable in any other respect now that the driver is gone — so putting the statement into a new
changeset would produce nothing but a misleading line.

Eighteen such statements survive across seventeen files. **Leave them.** They are inert, but not free to
delete: in sixteen of those files the statement sits inside a changeset that *does* run on MySQL, and
`ChangeSet.generateCheckSum()` hashes the whole change list regardless of `dbms` filtering — filtering
happens at execution time, not at checksum time. Removing one changes the stored `MD5SUM` and startup then
fails with `ValidationFailedException`. Clearing that would mean either `<validCheckSum>ANY</validCheckSum>`
on each changeset or a `clearCheckSums` run against every live database, both of which trade real
schema-drift protection for the removal of dead lines.

Two possible exceptions if a tidy-up is ever wanted: `002-fix-session-attributes-bytes.xml` and
`005-enable-row-level-security.xml` carry `dbms="postgresql"` on the `<changeSet>` element itself, so they
are filtered wholesale and should have no `DATABASECHANGELOG` row to mismatch. Verify before touching them:
`SELECT ID FROM DATABASECHANGELOG WHERE ID IN ('002','005-1','005-2')`.

**Do not read an existing `ENABLE ROW LEVEL SECURITY` line as evidence that a table is protected.** It is
not, and has not been since the Supabase move.

**Tests cannot catch a checksum mistake here.** `application-test.properties` uses `jdbc:h2:mem:testdb`,
rebuilt empty on every run, so Liquibase always writes fresh rows and has nothing to compare against. A
green `mvn verify` proves nothing about a changeset edit — the failure surfaces at `just start` against a
real database.

## GTFS Static and Realtime Data

This chapter documents findings from manual exploration of the Samtrafiken GTFS Regional
feed and the SL GTFS-RT VehiclePositions feed, using Stockholm pendeltåg line 43 as the
reference line throughout.

### Data Sources

- **Static feed:** GTFS Regional (Stockholm) from Trafiklab — downloaded periodically, roughly weekly updates
- **Realtime feed:** GTFS Regional Realtime from Trafiklab, Protobuf. Two files on the same key, at
  sibling paths under `https://opendata.samtrafiken.se/gtfs-rt/sl/`:
  - `VehiclePositions.pb` — where vehicles are. Polled by `GtfsRealtimeService`.
  - `TripUpdates.pb` — how late they were at the platforms they have passed. Polled alongside the
    positions since 2026-08-21; see below.
- **API library:** `com.google.transit:gtfs-realtime-bindings:0.0.8` for Protobuf parsing

### Key Identifiers

| Value | Meaning |
|---|---|
| `9011001004300000` | `route_id` for line 43 pendeltåg |
| `9022001xxxxxxxxx` | `stop_id` format used by Samtrafiken |
| `9021001xxxxxxxxx` | `parent_station` format (station grouping stops/platforms) |

---

### GTFS Static Feed

#### File Overview and Sizes (Stockholm Regional Feed)

| File | Size | Purpose |
|---|---|---|
| `agency.txt` | ~1KB | Transit operators in the feed |
| `attributions.txt` | ~2.8MB | Legal attribution requirements |
| `booking_rules.txt` | ~4KB | Rules for bookable/flex services |
| `calendar.txt` | ~26KB | Weekly service patterns (all zeros — not used by Samtrafiken) |
| `calendar_dates.txt` | ~180KB | Explicit date-based service definitions |
| `feed_info.txt` | tiny | Feed metadata, version, validity dates |
| `routes.txt` | ~31KB | All routes across all operators |
| `shapes.txt` | ~147MB | Route polyline geometry |
| `stop_times.txt` | ~140MB | Scheduled times at each stop per trip — largest file |
| `stops.txt` | ~1.5MB | Stop names and coordinates |
| `transfers.txt` | ~1.1MB | Interchange rules between routes |
| `trips.txt` | ~6MB | All trips across all operators (~88,600 rows) |

**Important:** `stop_times.txt` is ~140MB. Always filter by `trip_id` early — never load it fully into memory.

#### File Relationships and Join Chain

```
routes.txt       →  route_id
                        ↓
trips.txt        →  trip_id, service_id, shape_id, direction_id
                        ↓                    ↓
stop_times.txt   →  stop_id, stop_sequence,  calendar_dates.txt
                    arrival_time,            → which dates this trip runs
                    shape_dist_traveled
                        ↓
stops.txt        →  stop_name, stop_lat, stop_lon
```

#### routes.txt

**Key fields:** `route_id`, `agency_id`, `route_short_name`, `route_long_name`, `route_type`

**Finding:** Samtrafiken uses extended GTFS route types (not standard small integers):
- `100` = Railway/Rail service (pendeltåg)
- `700` = Bus
- `900` = Tram
- `401` = Metro (lines 17/18/19) — **verified against the feed 2026-08-20**, and it is what the
  `TransportMode` enum has always encoded. This entry previously said the code was unconfirmed.
- `1000` = Water transport (Waxholmsbolaget)

Standard GTFS types (2=rail, 3=bus) are not used.

**Never filter by `route_short_name` alone — line numbers are not unique across modes.** In this
feed, `17` and `19` are green line metro routes *and* Waxholmsbolaget ferry routes (`route_type`
1000); `43A`, `43B`, `43D`, `43M`, `43T` and `43X` all exist as "Ersätter Pendeltåget" replacement
buses (`route_type` 700, `route_id` `9011001098600000-*`) alongside the real line 43 train, which
carries its own genuine `43X` variant at `route_type` 100. A name-only match therefore picks up 219
trips that belong to ferries and rail-replacement buses and puts them on the metro and train
schematics. `GtfsParseService.matchesMonitoredRoute` checks name *and* `route_type` against
`TransportMode.getGtfsRouteType()`, which is why the parsed tables are correct; both diagnostic
scripts had the name-only bug and were corrected on 2026-08-20 by comparing them against the
database.

#### trips.txt

**Key fields:** `route_id`, `service_id`, `trip_id`, `direction_id`, `shape_id`, `samtrafiken_internal_trip_number`

**Findings:**
- Each row is one specific scheduled journey (one train, one direction, one departure)
- Line 43 has **1348 trips** in the full feed (all days, both directions)
- `trip_headsign` and `trip_short_name` are **empty** — do not rely on them
- `shape_id` is populated — use for drawing route geometry from `shapes.txt`
- `direction_id`: 0 or 1 distinguishing the two directions
- `samtrafiken_internal_trip_number` is a Samtrafiken extension field, not standard GTFS

#### calendar.txt and calendar_dates.txt

**Finding:** Samtrafiken does **not** use the weekday pattern columns in `calendar.txt` — every row has `0,0,0,0,0,0,0` for all days. Ignore `calendar.txt` entirely.

All scheduling is done via `calendar_dates.txt` with explicit dates:
- `exception_type = 1` → service runs on this date
- `exception_type = 2` → service removed on this date

The feed contains **707 unique service_ids** shared across ~88,600 trips. Line 43 alone uses **152 different service_ids**, of which **~41 are active on any given weekday**. Swedish public holidays are already excluded from weekday service_ids — Samtrafiken handles this.

**To find trips running today:**
1. Query `calendar_dates.txt` for today's date with `exception_type = 1` → collect active `service_id` values
2. Filter `trips.txt` by `route_id` AND active `service_id` values

For line 43 this yields approximately **230 trips on a normal weekday** (both directions, full day).

#### stop_times.txt

**Key fields:** `trip_id`, `arrival_time`, `departure_time`, `stop_id`, `stop_sequence`, `stop_headsign`, `pickup_type`, `drop_off_type`, `shape_dist_traveled`, `timepoint`

**Findings:**
- `stop_sequence` is populated and sequential — the primary ordering field for the schematic
- `shape_dist_traveled` is populated (meters along route) — use for proportional stop spacing in the schematic
- `stop_headsign` contains the **destination name** (last stop) and is consistent across all stops in a trip — reliable for display as "Train to X"
- `timepoint = 1` means exact scheduled times (not interpolated)
- Terminus behaviour via `pickup_type`/`drop_off_type`: first stop = pickup only, last stop = drop-off only

**Line 43 example trip** (trip_id `14010000656749468`):
- 20 stops, Bålsta → Västerhaninge
- Duration: ~75 minutes (08:24 → 09:39)
- Distance: 74,168 meters

#### stops.txt

**Key fields:** `stop_id`, `stop_name`, `stop_lat`, `stop_lon`, `location_type`, `parent_station`, `platform_code`

**Findings:**
- `location_type = 0` = individual stop/platform
- `parent_station` groups platforms under a station entity
- `platform_code` is populated — available for display if needed
- Coordinates are reliable and match real-world positions

---

### GTFS-RT VehiclePositions Feed

#### Parsing

```java
FeedMessage feed;
try (FileInputStream fis = new FileInputStream("/tmp/VehiclePositions.pb")) {
    feed = FeedMessage.parseFrom(fis);
}
```

The Stockholm regional feed contains approximately **1750 vehicle entities** at any given time.

#### Field Availability — Critical Findings

| Field | Populated? | Notes |
|---|---|---|
| `trip.route_id` | ❌ Never | Cannot filter by route_id in RT feed |
| `trip.trip_id` | ✅ Always | Primary join key to static data |
| `trip.direction_id` | ⚠️ Unreliable | Present but not trustworthy — derive from static data |
| `position.latitude` | ✅ Always | |
| `position.longitude` | ✅ Always | |
| `position.bearing` | ⚠️ Sometimes | Often 0.0 — treat 0.0 as missing |
| `current_stop_sequence` | ❌ Never | Always 0 — cannot use for stop placement |
| `stop_id` | ❌ Never | Always empty |
| `current_status` | ✅ Always | `IN_TRANSIT_TO` or `STOPPED_AT` |
| `timestamp` | ✅ Always | Present, but see below — it is not always as fresh as the position it is attached to |

#### Position freshness — the train feed is not the bus feed

**A populated `timestamp` does not mean the position under it is current.** Measured over two
five-minute samples of the live feed (August 2026, ~53 monitored vehicles per poll):

| mode | MOVED | STAMP-ONLY | FROZEN | median position age |
|---|---|---|---|---|
| BUS | 77% | 6% | 16% | 2 s |
| METRO | 58% | 2% | 38% | 11 s |
| TRAIN | 27% | **19%** | 53% | **29 s** |

*MOVED* = the position changed between consecutive reports; *STAMP-ONLY* = the timestamp advanced
while the position did not; *FROZEN* = neither moved.

Buses behave like live GPS: reports every couple of seconds, `speed` populated, position advancing
50–190 m each time. Trains do not. A train at line speed will repeat one position for minutes — one
observed run held the same coordinates for 3m38s and then jumped 6.1 km in a single report — and
while it repeats, the timestamp sometimes refreshes anyway. `speed` is `0.0` or `~-0.3` (noise) for
every train, which is the tell: this is not GPS off the vehicle.

**Why it matters:** `GtfsPredictionUtil` derives delay as `timestamp - scheduledTimeAt(position)`,
so a stamp fresher than the position charges the whole gap to the traffic. Excluding samples within
150 m of one of the trip's own stops — a vehicle dwelling at a platform legitimately repeats its
position — trains showed a p90 of 27 s and a maximum of 111 s of delay that was not happening, with
6% of samples inflated by over a minute; buses and the metro showed none. `GtfsPositionAnchors` is
the correction. The measured figures are a floor, not a ceiling: the metric anchors on the earliest
timestamp *observed* in the window, so a position already stale when the window opened is
undercounted.

Re-measure with `scripts/rt_freshness.py` rather than trusting these numbers — they describe an
upstream feed that is free to change. See "Diagnostic scripts" below.

#### Matching RT to Static Data

Since `route_id` is not present in the RT feed, matching is done via `trip_id`:

```
RT trip_id → trips.txt → confirms route_id (is this line 43?)
RT trip_id → stop_times.txt → ordered stop sequence for this trip
RT lat/lon  → geometric matching against stop coordinates → position on schematic
```

**To find all line 43 vehicles:**
1. Load all line 43 `trip_id` values into a `HashSet` (from cached trips table)
2. For each RT entity, check if `trip.getTripId()` is in the set
3. At 17:34 on a weekday, line 43 had **17 active vehicles**

#### Vehicle Placement on Schematic

Since `current_stop_sequence` is never populated, vehicle position on the schematic must be derived geometrically:

1. Get the ordered stop sequence for the vehicle's `trip_id` from `stop_times.txt`
2. Get coordinates for each stop from `stops.txt`
3. For each consecutive stop pair, calculate distance from vehicle lat/lon to that segment
4. The segment with minimum distance determines which two stops the vehicle is between
5. Use `shape_dist_traveled` from `stop_times.txt` for proportional placement within the segment

Use the Haversine formula for lat/lon distance calculations (available in standard libraries — do not implement from scratch).

---

### GTFS-RT TripUpdates Feed

**This file claimed for months that SL published no TripUpdates feed. That was wrong**, and the claim
had never been tested — it described what the application fetched. `TripUpdates.pb` sits at a sibling
path to `VehiclePositions.pb` and answers HTTP 200 on the same realtime key, with no separate
subscription. Probed 2026-08-20 with `scripts/rt_tripupdates.py`: 1620 trip updates, every one
carrying stop_time_updates, median 14 per trip.

#### Field availability

| Field | Populated? | Notes |
|---|---|---|
| `trip.trip_id` | ✅ 99% | Primary join key, same namespace as the static feed |
| `trip.route_id` | ❌ 0% | Absent here exactly as in VehiclePositions |
| `trip.start_date` | ✅ 100% | |
| `trip.schedule_relationship` | ✅ 100% | 1617 SCHEDULED, 2 ADDED, 1 CANCELED in one sample |
| `TripUpdate.timestamp` | ✅ 100% | Advances independently of the payload — a restamp is not news |
| `TripUpdate.delay` | ❌ 0% | The trip-level figure is never sent; read per stop instead |
| `TripUpdate.vehicle.id` | ✅ 96% | |
| `stop_time_update` | ✅ 100% | Median 14 per trip, max 100 |
| `…​.stop_sequence` / `.stop_id` | ✅ 100% | `stop_id` is a **platform** id (`9022001…`), not a parent station |
| `…​.arrival.delay` / `.time` | ✅ 99% | But see below — only meaningful for stops already passed |
| `…​.departure.delay` / `.time` | ✅ 99% | |
| `…​.arrival.uncertainty` | ⚠️ 27% | |
| `…​.schedule_relationship` | ❌ 0% | |

#### The feed reports backwards, and that is the whole point

**Only stops the vehicle has already passed carry a measurement.** Every stop still ahead carries
`delay = 0` and a `time` on an exact whole minute — that is the timetable, restated. Observed on a
line 43 trip at 07:34:

```
seq 1  9022001006091002  +127s  07:24:07   PAST
seq 2  9022001006081001   +34s  07:29:40   PAST
seq 3  9022001006071001   +61s  07:34:08   PAST
seq 4  9022001006061001     0s  07:36:00   future   <- timetable
seq 5  9022001006051001     0s  07:39:00   future   <- timetable
```

So for a **train** this is an observation feed, not a prediction feed: SL says how late the vehicle
*was* at each platform, and says nothing about where it is going.

**But that is a property of the mode, not of the feed — corrected 2026-08-21.** The paragraph above
generalised from one line 43 trip, and the generalisation is false for two thirds of what we monitor.
Counting monitored trips that were mid-journey, and asking whether *any* row ahead of the vehicle
carried a non-zero delay:

| mode | in progress | with a real delay on a row ahead |
|---|---|---|
| TRAIN | 15 | **0** |
| BUS | 7 | 7 |
| METRO | 42 | 42 |

Buses and the metro do get genuine forward predictions; trains get the timetable restated. Both
halves matter:

- **The zeros ahead are a trap, and the trap is live.** A row ahead with `delay = 0` sits at a
  timetable time, and for a late vehicle that time has often already passed — so "take the last row
  timed before now" reads a zero and reports a late train as punctual, precisely for the vehicles the
  whole exercise is about. Seen in a single snapshot: `seq 22 +131s 07:12:11` followed by
  `seq 23 +0s 07:13` with the clock at 07:14. The application's rule therefore bounds the search by
  **stop sequence**, taken from where the geometry places the vehicle, and never by the clock — see
  `GtfsTripUpdate.delayAtOrBefore`.
- **The forward predictions on buses and the metro are unused, and are a real improvement left on the
  table.** They are SL's own prediction for the stop the vehicle is heading to, where we currently use
  its measurement at the stop behind it. Adopting them needs a way to tell a genuine "predicted on
  time" from a timetable zero, which a non-zero delay gives directly and an exact zero does not.

*The instrument was wrong twice before it was right, which is worth remembering the next time a feed is
probed.* `observed_delay()` first read `stop_updates[0]` — the trip's **origin**, not its latest stop — so
the first delay distribution described how late each train had left an hour earlier. And the change detector
fingerprinted the first three stop_time_updates, which for a vehicle mid-journey are past stops whose delays
are final and never change again; it therefore reported 68% "static" for a feed that was updating normally.
Both were caught only by reading one train's raw stop list against the wall clock — which is the lesson: a
plausible aggregate is not evidence, and a single hand-checked example is.

**Read the delay off the last passed stop, never off `stop_updates[0]`.** The list begins at the
trip's origin and keeps passed stops in it, so index 0 is how late the vehicle left its first
station, possibly an hour earlier. `observed_delay()` in `rt_tripupdates.py` carries the corrected
rule — though note that its own boundary is the clock, which the finding above shows to be the unsafe
choice; the application does not follow it there. A zero from a stop ahead is the *absence* of a
measurement and must never be averaged in — doing so dilutes every real delay towards a punctual
network that does not exist.

**It still cannot supply predicted times**, for any mode. What a forward row carries is a delay and a
time for *one* stop, not a running prediction for the rest of the trip, and on the trains it carries
nothing at all. The timetable-plus-offset design in `GtfsPredictionUtil` stays; only where the offset
comes from changed.

#### Observed delay distribution

One snapshot, 2026-08-20 07:40, a weekday morning peak. Small samples; enough to bound a threshold,
not to hardcode one.

| mode | n | min | median | p90 | max | >3 min | >5 min |
|---|---|---|---|---|---|---|---|
| BUS | 13 | -109s | 22s | 146s | 219s | 7% | 0% |
| METRO | 43 | -18s | 19s | 67s | 86s | 0% | 0% |
| TRAIN | 20 | 0s | 27s | 245s | 290s | 15% | 0% |

- 76 of 84 monitored trips had a passed stop to report; the other 8 had only just left their origin,
  so **any consumer needs a fallback** for vehicles the feed cannot yet describe.
- Buses run genuinely **early** — 109 s at the extreme, which is a real measurement at a timing point
  and not a coarse match. Negative delays cannot simply be clamped away.
- The metro barely moves. A threshold shared across modes would never fire there.

#### Adopted 2026-08-21

`SamtrafikenProvider.fetchTripUpdates()` returns the measured delays keyed by trip id, fetched in the
same poll cycle as the positions so the two views of a vehicle are never a cycle apart. It has its own
`samtrafiken.gtfs-trip-updates-url`, since `samtrafiken.gtfs-realtime-url` names the VehiclePositions
file specifically. Cost is one extra fetch per cycle — 24 calls/minute against the ~46 the realtime
quota sustains, so the quota stays a non-constraint.

- **A trip update failure does not fail the cycle.** Positions are load-bearing and take the cycle
  down with them; trip updates degrade to the geometric delay that was the only source before, so
  `GtfsRealtimeCache.fetchTripUpdates()` logs and returns an empty map.
- **Only rows carrying a delay are kept**, and a trip with none is dropped rather than stored empty —
  an empty entry reads as a measured zero to anyone who forgets to check. Live counts: 1505 of 1510
  trips, 25044 delay rows.
- **`hasDelay()`, never `getDelay()` alone.** Protobuf answers 0 for an unset field, which is the one
  value that must not be mistaken for a measurement.
- `GtfsPipelineService.verifyRealtimeFeed()` now checks both feeds, separately, so one failing does
  not stop the other being checked and the log names which is down.

---

### Manual File Analysis — Shell Commands Reference

```bash
# Find route_id for a line
head -1 routes.txt && grep ",43," routes.txt

# Count trips for a route
grep 9011001004300000 trips.txt | wc -l

# Inspect trip structure
head -1 trips.txt && grep 9011001004300000 trips.txt | head -1

# Get unique service_ids for a route
grep 9011001004300000 trips.txt | cut -d',' -f2 | sort -u

# Save all service_ids for a route
grep 9011001004300000 trips.txt | cut -d',' -f2 | sort -u > line43_service_ids.txt

# Find which service_ids are active today
grep "^" line43_service_ids.txt | while read sid; do grep "^$sid,20260415,1" calendar_dates.txt; done

# Count trips running today for a route
grep "20260415,1" calendar_dates.txt | cut -d',' -f1 > today_service_ids.txt
grep 9011001004300000 trips.txt | grep -F -f <(sed 's/.*/,&,/' today_service_ids.txt) | wc -l

# Save all trip_ids for a route
grep 9011001004300000 trips.txt | cut -d',' -f3 > alltrips.txt

# Inspect stop_times for a trip
head -1 stop_times.txt && grep 14010000656749468 stop_times.txt

# Look up stops by stop_id
head -1 stops.txt && grep "9022001006101001\|9022001006171002" stops.txt
```

---

### Diagnostic scripts

`scripts/` holds throwaway-but-kept tools for questions the application log cannot answer. They are
not part of the build and nothing depends on them.

| Script | What it answers |
|---|---|
| `rt_freshness.py` | Whether a vehicle's reported position is as fresh as the timestamp attached to it, per mode. Polls VehiclePositions for a few minutes and classifies every consecutive pair of reports as MOVED / STAMP-ONLY / FROZEN, then estimates how much of the delay we would report is really just a stale position. This is the evidence behind `GtfsPositionAnchors`. |
| `bus_data_check.py` | Whether missing bus data is upstream or ours. Asks four independent sides of the same question — the key-free SL departures API, VehiclePositions, TripUpdates, and our own static tables — because empty realtime results prove nothing alone: a feed with no buses and a feed full of buses we can no longer recognise look identical from inside the application. The decisive part is per-line live coverage at one stop: lines with vehicles en route beside lines with none, at the same stop at the same moment, is SL tracking some and not others. `--stop <name>` checks any stop, `--skip-realtime` needs no key. Used 2026-08-21, when 12 of 14 bus lines at Brommaplan had nothing en route while 176 and 177 did. |
| `rt_tripupdates.py` | Whether SL publishes a TripUpdates feed on our realtime key, and whether it says anything VehiclePositions does not. Probes the URL and reports a field-availability table in the same shape as the one above, then polls both feeds together and cross-tabulates every consecutive pair: did the position move, did the trip update change? The cell that decides it is FROZEN x ADVANCED — a trip update that advances while the position is frozen is an observation the geometry cannot reach. `--probe-only` answers the existence question alone, in one request. Attributes trips to lines by querying the development database rather than reading the static extract — `gtfs_trip` is already filtered to the monitored routes, and the static zip is Bronze tier at 50 calls a month so it is never downloaded from a script. |

Conventions for anything added here: **no dependencies** — `rt_freshness.py` decodes the GTFS-RT
protobuf by field number rather than pulling in `gtfs-realtime-bindings`, and `rt_tripupdates.py`
shells out to the `mysql` client rather than importing a driver, so both run against a bare Python 3
with nothing installed. Secrets come from the environment first (`SAMTRAFIKEN_REALTIME_API_KEY`,
`DB_URL` / `DB_USERNAME` / `DB_PASSWORD`) and only then from the gitignored
`application-local.properties`; they are never printed and are scrubbed from error messages. A
database password additionally goes into a mode-600 defaults file rather than onto the command line
or into the environment, so it is never visible in `ps`.
**This repository is public** — no absolute paths from a developer's machine, no host details.

**The realtime feeds may be fetched freely; the static zip may not.** Realtime is 2 000 000 calls per
rolling 30 days, so a polling run costs nothing. The static feed is Bronze at **50 calls a month**,
and that is the same allowance the nightly pipeline lives on — five diagnostic downloads would be a
tenth of it. Scripts therefore read static data from the database, or failing that from whatever the
pipeline last unzipped into `/tmp/sl-gtfs-cache`; nothing here downloads `sl.zip`.

**Match lines with the variant rule, never by exact name.** Line 43 also runs as 43A, 43B, 43D, 43M,
43T and 43X. `GtfsNameUtil.baseLineName` strips one optional trailing letter and both the SQL and the
file reader in `rt_tripupdates.py` mirror it. An exact-match filter still reports a plausible count,
which is what makes the mistake worth naming here.

Attributing a vehicle to a line needs the unzipped static extract the pipeline leaves in
`/tmp/sl-gtfs-cache/unzipped`; `--gtfs` points at another one. The phantom-delay section greps the
140 MB `stop_times.txt` once and takes a minute or so.

### Database Caching Strategy

Static GTFS data for the monitored lines is cached in the database via the pipeline below, then loaded into
the in-memory `GtfsDataset` on startup. `/tmp` is the working area for download and unzip; the DB is the
durable store. All GTFS tables use natural GTFS keys — no synthetic IDs, no timestamp columns. RLS declared
on all tables per project rule, though it does not execute under MySQL.

The whole pipeline measured **54 seconds** on the Mac Mini (2026-08-06: 5s download of a 64.6 MB zip, 1s
unzip, 47s parse, peak heap 293 MB of 2048 MB). `stop_times` is 43.7s of that and the cost is the database,
not the file: each 10k-row batch takes ~2.3s regardless of how much of the 140 MB file it scanned, and the
final 68% — which matches no monitored trip — is read in 0.76s. Optimise the JDBC side if this ever needs
to be faster. For context, the same parse took roughly 47 *minutes* on Render.

**Pending:** `feed_version` column on `gtfs_download_log` — populate from `feed_info.txt` during parse.

**There is no admin UI over the pipeline.** The `/api/admin/gtfs/*` endpoints and the frontend's GTFS status
view were development scaffolding and were removed in August 2026. `gtfs_download_log` and the application
log are the whole story now; forcing a re-parse of a date already attempted means clearing the GTFS tables
and that row by hand.

## GTFS Pipeline

`GtfsDownloadJob` (`port.incoming.scheduled`) fires at 05:00 and on `ApplicationReadyEvent`. It is guarded
by `gtfs_download_log` (one attempt per date); the local profile adds a cap of 15 downloads per 30 days.

**Under the `local` profile a successful parse also writes 10 future-dated `PARSE_DONE` placeholder rows**
(`GtfsParseService`, `LOCAL_FUTURE_PLACEHOLDER_DAYS`). Since the guard is one attempt per date, those rows
suppress the next ten days of downloads — deliberate protection for the 50-calls-a-month static quota, which
a development machine starting the backend repeatedly would otherwise eat. Expect to see `gtfs_download_log`
rows dated up to ten days ahead in a dev database, all sharing the `create_date` of the parse that wrote
them; they are not stale data and must not be cleaned up. Production is unaffected — the block is
profile-gated.
`GtfsPipelineService.runPipeline()` orchestrates the phases: download → unzip → parse, then rebuilds the
in-memory dataset and calls `verifyRealtimeFeed()` — a single realtime fetch whose result is discarded, to keep
the realtime API exercised and to surface credential/quota/format problems in a log that is being read anyway.
Each phase writes start/end timestamps to `gtfs_download_log`. `GtfsDownloadException` (unchecked) aborts the pipeline;
`RestExceptionHandler` returns HTTP 500 for any that reach a controller. Pipeline failures trigger a Pushover
notification via `PushoverProvider.sendGtfsPipelineErrorNotification(phase, message)`.

`gtfs_monitored_route` is the source of truth for which lines are tracked. Seeded via Liquibase:
43/44 (TRAIN), 112/117 (BUS), 17/18/19 (METRO). Variant matching (e.g. 43X) is a uniform regex rule in
`GtfsNameUtil`, not a per-row flag. 112 exists to exercise route presentation logic — not shown in the
deviation pane. `@Profile("!test")` prevents the job from running in integration tests.

### Service responsibilities

Five services, deliberately split by phase so each has one reason to change.

| Service | Owns |
|---|---|
| `GtfsPipelineService` | Orchestration only: `recover → download → unzip → parse → rebuildDataset`, then `verifyRealtimeFeed()`. No logic of its own. |
| `GtfsDownloadService` | `/tmp/sl-gtfs-cache` and the zip. Download (once per date), unzip, crash recovery from a stuck `PARSE_START`. |
| `GtfsParseService` | CSV → DB. Filters the feed to monitored routes and writes the 5 GTFS tables. Owns the batching and `entityManager` lifecycle (class Javadoc). |
| `GtfsAccessService` | DB → memory. Holds the `AtomicReference<GtfsDataset>` and serves the read endpoints (`route-groups`, `status`). Never touches files. |
| `GtfsRealtimeService` | The live side: RT positions joined to the static dataset by `trip_id`. WIP — see the C-block in the frontend `CLAUDE.md`. |

Two stateless utils sit alongside: `GtfsNameUtil` (line-name/variant matching, shared by parse and access)
and `GtfsGeometryUtil` (`locateOnRoute()` — projection + Haversine, no Spring dependency).

**Read direction:** static data flows one way — file → DB → `GtfsDataset` — and only `GtfsAccessService`
crosses the DB→memory boundary. Everything serving a request reads from the in-memory dataset, never the
GTFS tables. Keep it that way; it is what makes the nightly rebuild atomic from a caller's point of view.
