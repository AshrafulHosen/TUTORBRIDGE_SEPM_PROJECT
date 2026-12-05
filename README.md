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

## API Endpoints

Interactive API documentation is served at `/swagger-ui.html` (OpenAPI JSON at `/v3/api-docs`). Every `/api/**` endpoint except registration and login requires a valid `Authorization: Bearer <jwt>` token.

| Method | Path | Role | Description |
|---|---|---|---|
| `POST` | `/api/auth/register` | Public | Register as `GUARDIAN` or `TUTOR`, create empty profile, return JWT (`201`) |
| `POST` | `/api/auth/login` | Public | Authenticate credentials (rate-limited 5/min/email), return JWT (`200`) |
| `POST` | `/api/auth/logout` | Authenticated | Revoke current token `jti` in `revoked_tokens` (`204`) |
| `GET` | `/api/auth/me` | Authenticated | Return current authenticated user summary (`200`) |
| `GET` | `/api/catalog` | Authenticated | List seeded subjects, Khulna areas, class levels, and mediums (`200`) |
| `GET` | `/api/tutors/me/profile` | `TUTOR` | Fetch tutor profile, completeness %, and `readyToApply` flag (`200`) |
| `PUT` | `/api/tutors/me/profile` | `TUTOR` | Update tutor profile, subjects, preferred areas, classes, mediums, salary (`200`) |
| `GET` | `/api/guardians/me/profile` | `GUARDIAN` | Fetch guardian profile and home area (`200`) |
| `PUT` | `/api/guardians/me/profile` | `GUARDIAN` | Update guardian name, phone, home area, and address (`200`) |
| `GET` | `/api/tutors/{id}` | Authenticated | Public tutor card without phone number (`200`) |
| `POST` | `/api/posts` | `GUARDIAN` | Publish tuition post, count matches ≥ 50, emit `PostPublished` (`201`) |
| `GET` | `/api/posts/mine` | `GUARDIAN` | List guardian's posts with total and new applicant counts (`200`) |
| `GET` | `/api/posts/{id}` | Owner / Tutor (open) / `ADMIN` | View post details (`404` for unauthorized guardians) (`200`) |
| `PUT` | `/api/posts/{id}` | Owner `GUARDIAN` | Edit post while `OPEN` with zero applications (`200` / `409`) |
| `PATCH` | `/api/posts/{id}/close` | Owner `GUARDIAN` | Close an `OPEN` or `IN_REVIEW` post (`200` / `409`) |
| `DELETE` | `/api/posts/{id}` | Owner `GUARDIAN` | Delete post with zero applications (`204` / `409`) |
| `GET` | `/api/posts` | `TUTOR` | Browse active posts with subject/area/class/minSalary filters & paging (`200`) |
| `GET` | `/api/posts/recommended` | `TUTOR` | Ranked recommendations (`score >= 40`) with breakdown & `applied` flag (`200`) |
| `POST` | `/api/posts/{postId}/applications` | `TUTOR` | Apply with complete profile (once per post), store match score (`201`) |
| `GET` | `/api/posts/{postId}/applications` | Owner `GUARDIAN` | List applicants by `matchScore` desc (`?status=`), phone masked until shortlisted (`200`) |
| `GET` | `/api/applications/mine` | `TUTOR` | List tutor's own applications (`200`) |
| `POST` | `/api/applications/{id}/shortlist` | Owner `GUARDIAN` | Move `APPLIED` → `SHORTLISTED`, revealing tutor phone (`200`) |
| `POST` | `/api/applications/{id}/reject` | Owner `GUARDIAN` | Reject an `APPLIED`, `SHORTLISTED`, or `DEMO_SCHEDULED` application (`200`) |
| `POST` | `/api/applications/{id}/accept` | Owner `GUARDIAN` | Atomically accept tutor, mark post `FILLED`, reject other active applicants (`200`) |
| `POST` | `/api/applications/{id}/withdraw` | Owner `TUTOR` | Withdraw an `APPLIED` application (`200`) |
| `POST` | `/api/applications/{id}/demo` | Owner `GUARDIAN` | Schedule future demo (`ONLINE` / `IN_PERSON`) from `SHORTLISTED` (`201`) |
| `GET` | `/api/demos/mine` | `GUARDIAN`, `TUTOR` | List participant demo sessions with both phone numbers (`200`) |
| `GET` | `/api/demos/{id}` | Participant | View demo session details (`404` for non-participants) (`200`) |
| `PUT` | `/api/demos/{id}` | Owner `GUARDIAN` | Reschedule demo session to a future timestamp (`200`) |
| `DELETE` | `/api/demos/{id}` | Owner `GUARDIAN` | Cancel demo and return application to `SHORTLISTED` (`204`) |
| `POST` | `/api/posts/{postId}/review` | Owner `GUARDIAN` | Create one review after post is `FILLED` for the `ACCEPTED` tutor (`201`) |
| `GET` | `/api/tutors/{tutorId}/reviews` | Authenticated | List a tutor's reviews newest first (`200`) |
| `PUT` | `/api/reviews/{id}` | Author `GUARDIAN` | Update review and recompute tutor's rating (`200`) |
| `DELETE` | `/api/reviews/{id}` | Author `GUARDIAN` or `ADMIN` | Delete review and recompute tutor's rating (`204`) |
| `GET` | `/api/notifications` | Authenticated | Fetch unread count and latest 30 notifications (`200`) |
| `POST` | `/api/notifications/read-all` | Authenticated | Mark all notifications for current user as read (`204`) |
| `GET` | `/api/admin/stats` | `ADMIN` | User/post counts, 14-day application chart (`Asia/Dhaka`), fill rate, pending verifications (`200`) |
| `GET` | `/api/admin/users` | `ADMIN` | Paginated user directory with `q`, `role`, and `pending` filters (`200`) |
| `POST` | `/api/admin/users/{id}/verify` | `ADMIN` | Verify tutor profile (`409` for non-tutors) (`200`) |
| `POST` | `/api/admin/users/{id}/suspend` | `ADMIN` | Suspend user (`409` for admins), revoking active access on next request (`200`) |
| `POST` | `/api/admin/users/{id}/restore` | `ADMIN` | Restore a suspended user to `ACTIVE` (`200`) |
| `GET` | `/api/admin/posts` | `ADMIN` | Paginated list of all tuition posts across statuses (`200`) |
| `GET` | `/api/admin/audit` | `ADMIN` | Paginated admin audit trail (`200`) |

## Design Patterns

- **Strategy** ([ScoreStrategy.java](src/main/java/com/tutorbridge/matching/strategy/ScoreStrategy.java), [SubjectScoreStrategy.java](src/main/java/com/tutorbridge/matching/strategy/SubjectScoreStrategy.java), [LocationScoreStrategy.java](src/main/java/com/tutorbridge/matching/strategy/LocationScoreStrategy.java), [SalaryScoreStrategy.java](src/main/java/com/tutorbridge/matching/strategy/SalaryScoreStrategy.java), [MatchingService.java](src/main/java/com/tutorbridge/matching/MatchingService.java)): Matching dimensions—subject overlap (`0.5`), Khulna area (`0.3`), and salary linear decay (`0.2`, down to zero at 30% below tutor minimum)—are each encapsulated behind `ScoreStrategy` after class-level and medium hard filters. `MatchingService` validates at startup that configured weights sum to `1.0`, aggregates any ordered Spring-injected strategy list without branching, and produces a clamped `0–100` score with per-criterion explanations.
- **State** ([ApplicationState.java](src/main/java/com/tutorbridge/application/state/ApplicationState.java), [AbstractApplicationState.java](src/main/java/com/tutorbridge/application/state/AbstractApplicationState.java), [AppliedState.java](src/main/java/com/tutorbridge/application/state/AppliedState.java), [ShortlistedState.java](src/main/java/com/tutorbridge/application/state/ShortlistedState.java), [DemoScheduledState.java](src/main/java/com/tutorbridge/application/state/DemoScheduledState.java), [AcceptedState.java](src/main/java/com/tutorbridge/application/state/AcceptedState.java), [RejectedState.java](src/main/java/com/tutorbridge/application/state/RejectedState.java), [WithdrawnState.java](src/main/java/com/tutorbridge/application/state/WithdrawnState.java), [ApplicationStateFactory.java](src/main/java/com/tutorbridge/application/state/ApplicationStateFactory.java)): Each `ApplicationStatus` maps to a dedicated state object that permits only legal transitions (`shortlist`, `scheduleDemo`, `cancelDemo`, `accept`, `reject`, `withdraw`). `AbstractApplicationState` rejects every disallowed move with `InvalidTransitionException` (HTTP `409`), keeping transition rules local and preventing services from bypassing the lifecycle.
- **Observer** ([DomainEvents.java](src/main/java/com/tutorbridge/common/event/DomainEvents.java), [NotificationListener.java](src/main/java/com/tutorbridge/notification/NotificationListener.java), [AuditListener.java](src/main/java/com/tutorbridge/admin/AuditListener.java), [BusinessMetrics.java](src/main/java/com/tutorbridge/monitoring/BusinessMetrics.java)): Domain services publish immutable event records (`PostPublished`, `ApplicationSubmitted`, `ApplicationStatusChanged`, `DemoScheduled`, `DemoRescheduled`, `DemoCancelled`, `PostFilled`, `UserSuspended`, `AdminAction`) via `ApplicationEventPublisher`. Listeners react through `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` with `Propagation.REQUIRES_NEW` so notifications, audit entries, and Micrometer counters never fire on rolled-back transactions.
- **Factory** ([NotificationFactory.java](src/main/java/com/tutorbridge/notification/NotificationFactory.java)): Converts any incoming domain event into targeted `Notification` instances (recipient, type, truncated ≤ 300-character message formatted in `Asia/Dhaka`, and deep link such as `#recommended`, `#post/<id>`, or `#applications`) via a single pattern-matching `switch`, keeping UI copy and routing decoupled from business services.

## Security

- **Stateless JWT Flow** ([JwtConfig.java](src/main/java/com/tutorbridge/config/JwtConfig.java), [JwtService.java](src/main/java/com/tutorbridge/auth/JwtService.java)): Issues 1-hour HS256 JWTs (`sub=userId`, `role`, `name`, `jti`, `iss=tutorbridge`) signed with `JWT_SECRET` (startup fails if `< 32` bytes). `SecurityConfig` sets `SessionCreationPolicy.STATELESS`, ignores CSRF for `/api/**`, and enforces `Content-Security-Policy: script-src 'self'`.
- **Password Policy & Hashing** ([PasswordPolicyValidator.java](src/main/java/com/tutorbridge/auth/PasswordPolicyValidator.java), [SecurityConfig.java](src/main/java/com/tutorbridge/config/SecurityConfig.java)): Passwords must be 8–72 characters with at least one letter and one digit, hashed using `BCryptPasswordEncoder(12)` (`$2a$12$` prefix verified in `AuthIT`).
- **Logout & Suspension Enforcement** ([TokenDenylist.java](src/main/java/com/tutorbridge/auth/TokenDenylist.java), [SecurityConfig.java](src/main/java/com/tutorbridge/config/SecurityConfig.java)): `POST /api/auth/logout` stores the token's `jti` until expiry (with hourly `@Scheduled` cleanup). On every API request, `JwtAuthenticationConverter` rejects revoked `jti` values and `SUSPENDED` accounts with HTTP `401`.
- **Login Rate Limiting & RFC 7807 Errors** ([LoginRateLimiter.java](src/main/java/com/tutorbridge/auth/LoginRateLimiter.java), [GlobalExceptionHandler.java](src/main/java/com/tutorbridge/common/GlobalExceptionHandler.java), [SecurityProblemHandlers.java](src/main/java/com/tutorbridge/common/SecurityProblemHandlers.java)): Login returns the same `401` message for unknown emails and wrong passwords and locks after 5 failed attempts per minute per email with HTTP `429` + `Retry-After`. Both filter-chain security failures and controller exceptions return RFC 7807 `ProblemDetail` JSON.
- **RBAC Matrix & Ownership Isolation**: Enforced in both URL rules (`SecurityConfig`) and `@PreAuthorize` annotations, with service-layer ownership checks returning `404` (never `403`) when a user probes another user's private resource.

| Resource Group | Public | `GUARDIAN` | `TUTOR` | `ADMIN` |
|---|---|---|---|---|
| Static UI, `/api/auth/register`, `/api/auth/login`, `/swagger-ui.html`, `/actuator/health`, `/actuator/prometheus` | Allow | Allow | Allow | Allow |
| `/api/auth/logout`, `/api/auth/me`, `/api/catalog`, `/api/notifications/**`, `/api/tutors/{id}`, `/api/tutors/{id}/reviews` | `401` | Allow | Allow | Allow |
| `/api/guardians/me/profile`, `/api/posts` (write/mine/close), `/api/applications/{id}/shortlist\|reject\|accept`, `/api/applications/{id}/demo`, `/api/posts/{id}/review` | `401` | Allow (owner) | `403` | `403` |
| `/api/tutors/me/profile`, `/api/posts` (browse/recommended), `/api/posts/{id}/applications` (apply), `/api/applications/mine`, `/api/applications/{id}/withdraw` | `401` | `403` | Allow | `403` |
| `/api/demos/mine`, `/api/demos/{id}` | `401` | Allow (participant) | Allow (participant) | `403` |
| `/api/reviews/{id}` (`DELETE`) | `401` | Author only | `403` | Allow |
| `/api/admin/**` | `401` | `403` | `403` | Allow |

## Getting Started (Local Development)
1. Start a local PostgreSQL 16 database matching [application-dev.yml](src/main/resources/application-dev.yml) (`tutorbridge` / `tutorbridge` / `tutorbridge-dev-only` on `localhost:5432`), or supply env vars for your own instance.
2. Run the application with the `dev` profile (or add `,demo` for disposable sample data):
   ```bash
   SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
   ```
3. Run unit tests, Testcontainers integration tests, and the JaCoCo coverage gate:
   ```bash
   ./mvnw verify
   ```

## Testing

| Suite | Runner | Scope | Count |
|---|---|---|---:|
| Unit Tests (`*Test`) | Maven Surefire | Services (Mockito), matching strategies, state transitions, notification factory, rate limiter, JWT, exception handler | **176** (19 classes) |
| Integration Tests (`*IT`) | Maven Failsafe + Testcontainers PostgreSQL 16 | End-to-end MockMvc HTTP, Flyway schema, RBAC, workflows, CRUD, admin, notifications, Actuator metrics, demo seeder | **58** (10 classes) |
| **Total** | `./mvnw verify` | Merged JaCoCo line coverage across `119` classes (minimum gate: `70%`) | **234** (**95.77%** line coverage) |

CI runs `sh mvnw -B verify` on every pull request and push to `develop` and `main`, uploads Surefire/Failsafe and JaCoCo reports as workflow artifacts, and verifies the Docker image builds.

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
- `main`: Protected release branch (accepts release PRs from `develop` and triggers production CD).
- `develop`: Protected default integration branch (daily feature/fix/chore PRs require 1 approval and green CI).
- Feature work uses short-lived branches (`feature/*`, `chore/*`, `fix/*`, `docs/*`, `test/*`, `ci/*`) merged via PRs into `develop` with **"Create a merge commit"**.
- Required status check on both `main` and `develop`: **`CI / Build, test and coverage`**, with **Do not allow bypassing** enforced for admins as well.
- See [Branch Protection Rules](docs/branch-protection.md) and [CI Failure & Fix Demonstration](docs/ci-cd.md) for rule checklists, screenshots, and CI verification evidence.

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

## Team & Contributions

| Member | Role | Owned Modules & Key Pull Requests |
|---|---|---|
| **AshrafulHosen** | Developer A (Team Lead) | Project setup, profiles & shared contracts ([PR #1](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/1)), JWT auth, BCrypt(12), logout & RBAC ([PR #7](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/7)), Docker & Compose ([PR #8](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/8)), GitHub Actions CI ([PR #11](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/11)), Render CD & Blueprint ([PR #19](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/19)), CI failure/fix demo ([PR #24](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/24)), README architecture, ER, API & security docs ([PR #23](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/23)) |
| **Toufiq Hasan** | Developer B (Member 2) | V1 schema, JPA entities & M:M mappings ([PR #3](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/3)), Tutor/Guardian profiles & Catalog API ([PR #5](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/5)), Strategy matching engine ([PR #6](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/6)), Tuition posts CRUD & recommendations ([PR #10](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/10)), Frontend shell & auth pages ([PR #12](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/12)), Guardian & Tutor UI ([PR #13](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/13)), Railway deployment & docs ([PR #15](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/15)), UI/demo alignment fix ([PR #16](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/16)) |
| **SadiqBinShahidullah** | Developer C (Member 3) | Application State pattern ([PR #4](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/4)), Application workflow ([PR #9](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/9)), Demo sessions & Reviews CRUD ([PR #14](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/14)), Notifications (Observer + Factory) & Admin/Audit ([PR #17](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/17)), Actuator, Prometheus & Grafana monitoring ([PR #18](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/18)), Admin UI, demo/review UI & `DemoDataSeeder` ([PR #21](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/21)), Demo seed fix ([PR #25](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/pull/25)) |
