# TutorBridge

[![CI](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/actions/workflows/ci.yml/badge.svg)](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/actions/workflows/ci.yml)
[![CD](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/actions/workflows/cd.yml/badge.svg)](https://github.com/AshrafulHosen/TUTORBRIDGE_SEPM_PROJECT/actions/workflows/cd.yml)

A tuition-matching platform for Khulna built with Java 21, Spring Boot 3.5, PostgreSQL 16, and Spring Security.

## Roles
- **ADMIN**: Verifies tutors, suspends and restores accounts, views platform stats and audit logs.
- **TUTOR** (seller): Completes a tuition profile, browses matched posts, applies, attends demos.
- **GUARDIAN** (buyer): Posts tuition requirements, reviews matched applicants, shortlists, schedules demos, accepts tutors, and writes reviews.

## Tech Stack
- Java 21, Spring Boot 3.5, Maven (`./mvnw`)
- Spring Web, Spring Data JPA, Flyway, PostgreSQL 16
- Spring Security (Stateless HS256 JWT + BCrypt)
- Springdoc OpenAPI (`/swagger-ui.html`) & Actuator
- JUnit 5, Mockito, Testcontainers, JaCoCo (70% line coverage gate)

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
