# TutorBridge

[![CI](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/actions/workflows/ci.yml/badge.svg)](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/actions/workflows/ci.yml)
[![CD](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/actions/workflows/cd.yml/badge.svg)](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/actions/workflows/cd.yml)
![Java](https://img.shields.io/badge/Java-21-0f766e)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5-0f766e)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-0f766e)

**TutorBridge** is a tuition-matching platform for Khulna (CSE 3220 Software Engineering Lab project). Guardians post tuition requirements, the Strategy-based matching engine scores compatible tutors across subject, Khulna area, and salary, and both sides move transparently through application, shortlisting, demo scheduling, acceptance, and verified tutor reviews.

- **Live Render URL:** https://tutorbridge.onrender.com *(update to your Render service URL if different)*
- **Swagger UI:** `/swagger-ui.html` · **Health Check:** `/actuator/health`

## Roles

| Role | Marketplace Side | Core Capabilities |
|---|---|---|
| **ADMIN** | Platform Moderator | Verifies tutors, suspends and restores accounts (immediately invalidating active JWTs), monitors platform stats, and inspects the audit log |
| **TUTOR** | Seller (offers tuition) | Completes profile (subjects, areas, class levels, mediums, salary range), views ranked recommendations, applies, attends demos, and withdraws pending applications |
| **GUARDIAN** | Buyer (seeks tutor) | Publishes/edits/closes/deletes tuition posts, reviews ranked applicants (phone masked until shortlisted), schedules/reschedules/cancels demos, accepts a tutor, and rates them |

> **Demo & Admin Accounts:** See [Synthetic demo data (opt-in)](#synthetic-demo-data-opt-in) for local `demo` profile credentials (`Demo12345` for `demo.guardian1..5@tutorbridge.example` and `demo.tutor1..15@tutorbridge.example`), and `ADMIN_EMAIL` / `ADMIN_PASSWORD` for the Flyway-seeded `ADMIN`.

## Tech Stack
- Java 21, Spring Boot 3.5, Maven (`./mvnw`)
- Spring Web, Spring Data JPA, Flyway, PostgreSQL 16
- Spring Security (Stateless HS256 JWT + BCrypt)
- Springdoc OpenAPI (`/swagger-ui.html`) & Actuator
- JUnit 5, Mockito, Testcontainers, JaCoCo (70% line coverage gate)

## Architecture

TutorBridge follows a **package-by-feature** layered architecture with stateless JWT security at the edge, thin REST controllers, transactional services enforcing ownership and design patterns, and post-commit domain events for side effects.

```mermaid
flowchart TD
    UI["Browser Client (Static HTML / CSS / JS)"] --> SEC["Security Filter Chain (Stateless HS256 JWT + TokenDenylist + CSP)"]
    SEC --> CTRL["REST Controllers (Auth, Profile, Catalog, Post, Application, Demo, Review, Notification, Admin)"]
    CTRL --> EX["GlobalExceptionHandler (RFC 7807 ProblemDetail)"]
    CTRL --> SVC["Domain Services (Auth, Profile, Post, Application, Demo, Review, Admin)"]
    SVC --> PAT["Design Patterns (ScoreStrategy Matching, ApplicationState Lifecycle)"]
    SVC --> REPO["Spring Data JPA Repositories"]
    REPO --> DB["PostgreSQL 16 (Flyway V1 + V2__SeedAdmin)"]
    SVC -->|ApplicationEventPublisher| EVT["DomainEvents"]
    EVT -->|AFTER_COMMIT + REQUIRES_NEW| NOTIF["NotificationListener + NotificationFactory"]
    EVT -->|AFTER_COMMIT + REQUIRES_NEW| AUDIT["AuditListener (AuditLog)"]
    EVT -->|AFTER_COMMIT| METRICS["BusinessMetrics (Actuator / Prometheus)"]
    NOTIF --> REPO
    AUDIT --> REPO
```

### Package Layout

```text
com.tutorbridge
├── config/          SecurityConfig, JwtConfig, JwtProperties, ClockConfig, WebConfig,
│                    migration/V2__SeedAdmin, DemoDataSeeder (@Profile("demo"))
├── auth/            AuthController, AuthService, JwtService, LoginRateLimiter,
│                    TokenDenylist, RevokedToken, StrongPassword, PasswordPolicyValidator, dto/
├── user/            User, Role, UserStatus, TutorProfile, GuardianProfile,
│                    ProfileController, ProfileService, repositories, dto/
├── catalog/         Subject, Area, CatalogController, repositories
├── tuition/         TuitionPost, PostStatus, PostController, PostService, repository, dto/
├── matching/        MatchingService, MatchResult, MatchPart,
│                    strategy/ (ScoreStrategy, SubjectScoreStrategy, LocationScoreStrategy, SalaryScoreStrategy)
├── application/     Application, ApplicationStatus, ApplicationController, ApplicationService,
│                    repository, dto/, state/ (ApplicationState, 6 state classes, ApplicationStateFactory)
├── demo/            DemoMode, DemoSession, DemoController, DemoService, repository, dto/
├── review/          Review, ReviewController, ReviewService, repository, dto/
├── notification/    Notification, NotificationController, NotificationService,
│                    NotificationFactory, NotificationListener, repository, dto/
├── admin/           AdminController, AdminService, AuditLog, AuditListener, repository, dto/
├── monitoring/      BusinessMetrics (Micrometer counters & gauges)
└── common/          BaseEntity, exceptions, InvalidTransitionException, GlobalExceptionHandler,
                     SecurityProblemHandlers, TakaAmountDeserializer, event/DomainEvents
```

## Data Model & ER Diagram

Flyway migration [V1__init.sql](src/main/resources/db/migration/V1__init.sql) creates the schema with `1:1`, `1:M`, `M:1`, and `@ManyToMany` relationships:

```mermaid
erDiagram
    users ||--o| tutor_profiles : "1:1"
    users ||--o| guardian_profiles : "1:1"
    areas ||--o{ guardian_profiles : "home_area (M:1)"
    tutor_profiles ||--o{ tutor_subjects : "M:M"
    subjects ||--o{ tutor_subjects : "M:M"
    tutor_profiles ||--o{ tutor_areas : "M:M"
    areas ||--o{ tutor_areas : "M:M"
    tutor_profiles ||--o{ tutor_class_levels : "1:M strings"
    tutor_profiles ||--o{ tutor_mediums : "1:M strings"
    users ||--o{ tuition_posts : "guardian (1:M)"
    areas ||--o{ tuition_posts : "area (1:M)"
    tuition_posts ||--o{ post_subjects : "M:M"
    subjects ||--o{ post_subjects : "M:M"
    tuition_posts ||--o{ applications : "1:M"
    users ||--o{ applications : "tutor (1:M)"
    applications ||--o| demo_sessions : "1:1"
    tuition_posts ||--o| reviews : "1:1"
    users ||--o{ reviews : "guardian & tutor (M:1)"
    users ||--o{ notifications : "recipient (1:M)"
    users ||--o{ audit_logs : "admin (1:M)"

    users {
        bigint id PK
        varchar name
        varchar email UK
        varchar password_hash
        varchar phone
        varchar role
        varchar status
    }
    tutor_profiles {
        bigint id PK
        bigint user_id FK
        varchar institution
        integer salary_min
        integer salary_max
        boolean verified
        double rating_avg
        integer rating_count
    }
    guardian_profiles {
        bigint id PK
        bigint user_id FK
        bigint home_area_id FK
        varchar address_line
    }
    subjects {
        bigint id PK
        varchar name UK
    }
    areas {
        bigint id PK
        varchar name UK
    }
    tutor_subjects {
        bigint tutor_profile_id PK,FK
        bigint subject_id PK,FK
    }
    tutor_areas {
        bigint tutor_profile_id PK,FK
        bigint area_id PK,FK
    }
    tutor_class_levels {
        bigint tutor_profile_id PK,FK
        varchar class_level PK
    }
    tutor_mediums {
        bigint tutor_profile_id PK,FK
        varchar medium PK
    }
    tuition_posts {
        bigint id PK
        bigint guardian_id FK
        bigint area_id FK
        varchar title
        varchar class_level
        varchar medium
        integer salary
        integer days_per_week
        varchar status
    }
    post_subjects {
        bigint post_id PK,FK
        bigint subject_id PK,FK
    }
    applications {
        bigint id PK
        bigint post_id FK
        bigint tutor_id FK
        integer match_score
        varchar status
    }
    demo_sessions {
        bigint id PK
        bigint application_id FK
        timestamptz scheduled_at
        varchar mode
        varchar location
    }
    reviews {
        bigint id PK
        bigint post_id FK
        bigint guardian_id FK
        bigint tutor_id FK
        integer rating
    }
    notifications {
        bigint id PK
        bigint recipient_id FK
        varchar type
        varchar message
        boolean read
    }
    audit_logs {
        bigint id PK
        bigint admin_id FK
        varchar action
        varchar target_type
        bigint target_id
    }
    revoked_tokens {
        varchar jti PK
        timestamptz expires_at
    }
```

## Getting Started (Local Development)
1. Copy `.env.example` to `.env` and fill in local values, or use the `dev` Spring profile with a local PostgreSQL 16 database.
2. Run tests and coverage verification:
   ```bash
   ./mvnw verify
   ```

## Run with Docker
All runtime configuration and credentials are loaded from `.env` (no default passwords are embedded in `docker-compose.yml`).

1. Create `.env` from the template and replace all placeholder secrets:
   ```bash
   cp .env.example .env
   ```
   Ensure `JWT_SECRET` is at least 32 characters long and `DB_PASSWORD` / `ADMIN_PASSWORD` are set.
2. Build and start PostgreSQL 16 and the TutorBridge API:
   ```bash
   docker compose down -v && docker compose up --build
   ```
3. Verify health and Swagger UI:
   - Health check: `http://localhost:${PORT}/actuator/health`
   - Swagger UI: `http://localhost:${PORT}/swagger-ui.html`

## Git Workflow & Branch Protection
- `main`: Protected release branch.
- `develop`: Protected integration branch (PRs require 1 approval and green CI).
- Feature work uses short-lived branches (`feature/*`, `chore/*`, `fix/*`, `docs/*`) merged via PRs into `develop`.
- See [Branch Protection Rules](docs/branch-protection.md) for full details.

## CI/CD

TutorBridge automates quality checks on every pull request and deploys automatically from `main` to Render once CI passes.

```mermaid
flowchart LR
    F["feature/* PR"] --> CI1["CI (Build, test & coverage)"]
    CI1 --> D["develop"]
    D --> R["Release PR (develop -> main)"]
    R --> CI2["CI on main"]
    CI2 --> M["main"]
    M --> CD["CD (Render Deploy Hook + Health Poll)"]
    CD --> RN["Render Production"]
```

- **CI (`.github/workflows/ci.yml`):** Runs `sh mvnw -B verify` (unit tests, Testcontainers integration tests, and JaCoCo 70% line-coverage gate), uploads test/coverage reports, and verifies the Docker image builds.
- **CD (`.github/workflows/cd.yml`):** Triggers after `CI` succeeds on `main` (or via manual `workflow_dispatch`), calls the Render deploy hook, and polls `/actuator/health` every 15 seconds for up to 10 minutes until it returns `UP`.

### Required GitHub Actions Secrets

| Secret | Purpose |
|---|---|
| `RENDER_DEPLOY_HOOK` | Render Web Service deploy hook URL (`POST` triggers a fresh Docker deploy with Auto-Deploy off) |
| `RENDER_URL` | Public base URL of the Render Web Service (e.g., `https://tutorbridge.onrender.com`) used to poll `/actuator/health` |

## Deployment

TutorBridge ships as a single multi-stage Docker image ([Dockerfile](Dockerfile)) with all runtime configuration supplied through environment variables. Both Render (primary) and Railway (secondary) run the exact same image and environment contract.

### Shared Environment Contract

| Variable | Required | Description |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | Yes | Set to `prod` in cloud deployments |
| `PORT` | Platform-set | HTTP port (`8080` default in Docker; injected automatically by Render/Railway) |
| `DB_URL` | Yes | JDBC URL (`jdbc:postgresql://<host>:<port>/<database>`) |
| `DB_USER` | Yes | PostgreSQL username |
| `DB_PASSWORD` | Yes | PostgreSQL password |
| `JWT_SECRET` | Yes | HS256 signing key (at least 32 random bytes) |
| `ADMIN_EMAIL` | Yes | Initial admin account email seeded by `V2__SeedAdmin` |
| `ADMIN_PASSWORD` | Yes | Initial admin password (hashed with BCrypt 12 on first boot) |

### 1. Render (Primary Production)
1. **Provision PostgreSQL:** Create a new **Render PostgreSQL** instance and copy its internal host, port, database name, username, and password.
2. **Create Web Service:** Connect the GitHub repository, select **Runtime: Docker**, branch `main`, **Auto-Deploy: Off** (handled by GitHub Actions `cd.yml`), and **Health Check Path:** `/actuator/health`.
3. **Configure Environment Variables:** Set `SPRING_PROFILES_ACTIVE=prod`, `DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `ADMIN_EMAIL`, and `ADMIN_PASSWORD` in the Render dashboard.
4. **Wire CD:** Copy the service's **Deploy Hook** URL into GitHub repository secrets as `RENDER_DEPLOY_HOOK`, and add the public service URL as `RENDER_URL`. Every merge to `main` with green CI automatically triggers deployment and polls `/actuator/health`.

### 2. Railway (Secondary Deployment)
The repository includes [railway.json](railway.json) configured with `DOCKERFILE` builder, `/actuator/health` health check, and `ON_FAILURE` restart policy.

1. **Authenticate and initialize:**
   ```bash
   railway login
   railway init
   ```
2. **Add PostgreSQL:**
   ```bash
   railway add --database postgres
   ```
3. **Set service variables** (referencing Railway's Postgres variables):
   - `SPRING_PROFILES_ACTIVE=prod`
   - `DB_URL=jdbc:postgresql://${{Postgres.PGHOST}}:${{Postgres.PGPORT}}/${{Postgres.PGDATABASE}}`
   - `DB_USER=${{Postgres.PGUSER}}`
   - `DB_PASSWORD=${{Postgres.PGPASSWORD}}`
   - `JWT_SECRET=<32+ byte random string>`
   - `ADMIN_EMAIL=<admin email>`
   - `ADMIN_PASSWORD=<admin password>`
4. **Deploy and expose:**
   ```bash
   railway up
   railway domain
   ```
5. **Smoke test:** Open `https://<your-railway-domain>/actuator/health` and verify `{"status":"UP"}`, then sign in via `/login.html` or `/swagger-ui.html`.

### Platform Comparison

| Aspect | Render (Primary) | Railway (Secondary) |
|---|---|---|
| **Deploy trigger** | GitHub Actions `cd.yml` via `RENDER_DEPLOY_HOOK` after `main` CI passes | `railway up` CLI or GitHub auto-deploy |
| **Build method** | `Dockerfile` (multi-stage Maven + Temurin 21 JRE) | `Dockerfile` via `railway.json` |
| **Database** | Render Managed PostgreSQL 16 | Railway Managed PostgreSQL 16 |
| **Env vars** | Configured in Render Environment tab (`DB_URL`, `JWT_SECRET`, etc.) | Configured in Railway Variables tab using `${{Postgres.*}}` references |
| **Health check** | `/actuator/health` (polled by Render & `cd.yml`) | `/actuator/health` (configured in `railway.json`) |

## Synthetic demo data (opt-in)

The `demo` Spring profile seeds an isolated demonstration database on startup. Use it only
with a disposable local PostgreSQL database, for example by setting
`SPRING_PROFILES_ACTIVE=dev,demo` in the local process environment and starting the app
with `./mvnw spring-boot:run` (PowerShell: `.\mvnw.cmd spring-boot:run`). Do not enable
`demo` on Render, Railway, or any production deployment. Seeding runs only if the database
has no guardian accounts; restarting does not duplicate the fixture. Existing accounts are
never deleted. The Flyway-seeded admin account still uses your configured `ADMIN_EMAIL`
and `ADMIN_PASSWORD`—the demo password does not apply to it.

All synthetic guardian and tutor accounts use password `Demo12345`:

| Role | Email addresses |
|---|---|
| Guardian | `demo.guardian1@tutorbridge.example` through `demo.guardian5@tutorbridge.example` |
| Tutor | `demo.tutor1@tutorbridge.example` through `demo.tutor15@tutorbridge.example` |
| Suspended tutor | `demo.spam@tutorbridge.example` (cannot sign in until restored by an admin) |

The fixture includes 10 posts across OPEN, IN_REVIEW, FILLED and CLOSED; 14 applications
across all application states; a future demo, a filled-post review, and read/unread
notifications. Application dates span the last 14 days for the admin chart. Sign in as
guardian 3 to inspect a filled post and review, guardian 1 to reschedule or cancel the
active demo, or tutor 4 to view its participant-only demo details. The calendar export
uses a one-hour event duration because demo sessions have no duration field; times are
stored in UTC and displayed in Asia/Dhaka. The admin account can inspect verification,
moderation, all posts, and audit screens.

## Monitoring

TutorBridge uses Spring Boot Actuator and Micrometer to export Prometheus metrics. The optional
Docker Compose `monitoring` profile starts Prometheus (15-second scrape interval) and Grafana with
an automatically provisioned Prometheus data source and TutorBridge dashboard. Prometheus scrapes
`app:8080/actuator/prometheus` on the internal Compose network. The monitoring web interfaces bind
to localhost only; this profile does not change Render or Railway deployment.

Actuator exposes `/actuator/health`, `/actuator/info`, `/actuator/metrics`, and
`/actuator/prometheus`. Health and Prometheus are public for health checks and scraping; info and
metrics require an authenticated JWT. Other Actuator endpoints, including `env` and `heapdump`,
are not exposed. The info endpoint reports the application name and version. All metrics have
`application=tutorbridge`; HTTP request-duration histogram buckets support the P95 latency panel.

| Business metric | Meaning |
|---|---|
| `tutorbridge_posts_total` | Successfully committed tuition-post creations (Micrometer counter `tutorbridge.posts.created`; the Prometheus exporter strips its reserved `_created` suffix) |
| `tutorbridge_applications_submitted_total` | Successfully committed application submissions |
| `tutorbridge_applications_accepted_total` | Applications transitioned to ACCEPTED, counted once |
| `tutorbridge_logins_total{result="success"}` | Successful token-issuing logins |
| `tutorbridge_logins_total{result="failure"}` | Rejected credential, suspended-account, or rate-limited login attempts |
| `tutorbridge_posts_open` | Current count of OPEN posts, queried from PostgreSQL at scrape time |

Counters are process-lifetime values and reset when the application restarts; the open-post gauge
reflects current database state. Tags contain no email addresses, user IDs, tokens, or passwords.
The dashboard also shows HTTP request rate, P95 latency, 5xx percentage, JVM heap, and active
HikariCP database connections.

1. Copy `.env.example` to a local `.env` and replace the placeholders. In addition to the normal
   database/JWT/admin variables, set `GRAFANA_ADMIN_USER` and a strong
   `GRAFANA_ADMIN_PASSWORD`. `.env` is Git-ignored; do not commit it.
2. Start the stack: `docker compose --profile monitoring up --build -d`.
3. Confirm containers with `docker compose --profile monitoring ps`, then open:
   - App health: `http://localhost:8080/actuator/health` (or the host `PORT` in `.env`)
   - Prometheus targets: `http://localhost:9090/targets` (the `tutorbridge` target should be **UP**)
   - Grafana: `http://localhost:3000` (sign in using the `.env` Grafana credentials, then open
     **Dashboards → TutorBridge → TutorBridge — Monitoring**)
4. To inspect exported data, open `/actuator/prometheus` or query
   `tutorbridge_posts_total` in Prometheus. Generate local development activity if the
   counters are still zero. The Grafana dashboard is provisioned automatically; no import is needed.
5. Stop only the monitoring interfaces with
   `docker compose --profile monitoring stop prometheus grafana`. To stop the entire local stack
   while retaining its named data volumes, use `docker compose --profile monitoring down` (without
   `-v`).

Monitoring screenshots captured from the local stack:

![Prometheus target health showing the TutorBridge target UP](docs/screenshots/monitoring/prometheus-targets.png)

![Provisioned TutorBridge Grafana dashboard showing live monitoring panels](docs/screenshots/monitoring/grafana-dashboard.png)

![TutorBridge Grafana dashboard showing posts, applications, logins, and open-post metrics](docs/screenshots/monitoring/grafana-business-metrics.png)

![TutorBridge Actuator health endpoint reporting UP](docs/screenshots/monitoring/application-health.png)
