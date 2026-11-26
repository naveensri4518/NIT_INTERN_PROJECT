# Deployment

**Status: not deployed.** This document prepares the project for hosting. No service has been created, and no
URL has been tested. Verify every step on a real account before relying on it.

No Docker image or Dockerfile is used.

## 1. Constraints that shape the plan

| Constraint | Effect |
|------------|--------|
| Render has no native Java runtime. Its native runtimes are Node, Python, Ruby, Go, Rust and Elixir. Other languages need a Docker image, which this project does not use. | The frontend goes on Render as a static site. The backend goes on a host with native Java and Maven build support. |
| The session cookie is `SameSite=Strict` (`SessionCookies.java`). | The browser sends it only when the page and the API share a site. A frontend on `app.example.edu` and an API on `api.example.edu` share a site. Two unrelated hosts, such as two `onrender.com` subdomains, do not, so login would fail. |
| Render's managed database is PostgreSQL. | The application needs MySQL 8, so a MySQL host is needed separately. |
| Flyway migration V2 creates triggers. | The MySQL host must allow trigger creation for the application user (see section 4.3). |

**Recommended layout:** one registrable domain with two subdomains, for example `app.example.edu` for the frontend and
`api.example.edu` for the backend. Both must use HTTPS.

## 2. Frontend (static site on Render)

The frontend is a Vite build. It is configured by `render.yaml` in the repository root.

### 2.1 Configuration

| Setting | Value | Notes |
|---------|-------|-------|
| Type | Static site (`runtime: static`) | Native, no Docker |
| Root directory | `frontend` | |
| Build command | `npm ci && npm run build` | |
| Publish directory | `dist` | |
| Node version | `NODE_VERSION=22.12.0` | Vite 8 needs Node 20.19+ or 22.12+ |
| Rewrite rule | `/*` to `/index.html` | Lets React Router handle deep links |
| `VITE_API_BASE_URL` | `https://api.example.edu/api` | **Build-time value.** Vite writes it into the bundle, so change it and redeploy whenever the API URL changes |

### 2.2 Steps

1. In Render, create a **Blueprint** from the repository. Render reads `render.yaml`.
2. Before the first deploy, replace `https://api.example.edu/api` in `render.yaml` with the real backend URL.
3. Add the custom domain `app.example.edu` to the static site, and point DNS to Render as its dashboard instructs.
4. Deploy. Check that `https://app.example.edu` shows the sign-in page.

### 2.3 Local production build

```powershell
cd frontend
npm ci
$env:VITE_API_BASE_URL = "https://api.example.edu/api"
npm run build
```

The output is in `frontend/dist`. Nothing in `dist` is secret, but never place a secret in a `VITE_` variable: anything with
that prefix ends up in the browser.

## 3. Backend (Java service on a host with native Java)

Render cannot build this backend without Docker. Choose a host that builds Maven projects with Java 21 natively. Check the
current platform documentation for Java support, build commands and pricing before choosing. This project has not
verified any specific host.

### 3.1 Build and start

| Step | Command |
|------|---------|
| Build | `cd backend && chmod +x mvnw && ./mvnw -B clean package -DskipTests` |
| Start | `java -jar backend/target/nexora-erp-backend-0.1.0-SNAPSHOT.jar` |
| Health check path | `/api/health` (returns `UP` when the server and database are reachable) |
| Java version | 21 |

On Windows, use `.\mvnw.cmd -B clean package -DskipTests` and `java -jar target\nexora-erp-backend-0.1.0-SNAPSHOT.jar`.

The application reads the port from `SERVER_PORT`, then `PORT`, then 8080. Hosts usually set `PORT`.

### 3.2 Environment variables

Set these in the host's dashboard or secret store. Never commit them. The full list is in
[backend/.env.example](../backend/.env.example).

| Variable | Required | Example or rule |
|----------|----------|-----------------|
| `DB_URL` | Yes | `jdbc:mysql://<host>:3306/nexora_erp` |
| `DB_USERNAME` | Yes | The application database user |
| `DB_PASSWORD` | Yes | Secret |
| `JWT_SECRET` | Yes | At least 32 random characters. Secret. The app refuses to start without it |
| `CORS_ALLOWED_ORIGINS` | Yes | `https://app.example.edu` |
| `AUTH_COOKIE_SECURE` | Yes | `true` (the default). Keep it true in production |
| `JWT_EXPIRATION_MINUTES` | No | `60` (default) |
| `COMPANY_NAME`, `COMPANY_GSTIN`, `COMPANY_ADDRESS`, `COMPANY_STATE_CODE`, `COMPANY_STATE_NAME` | Yes for invoices | Replace the placeholders with the real seller details before issuing invoices |
| `SEED_BENCHMARK_DATA` | No | Only for the demo, once. See section 4.4 |
| `SEED_USER_PASSWORD` | Only with seeding | Secret. Set it, seed, then remove it |

### 3.3 Cookie and CORS checks

- The API must be served over HTTPS on `api.example.edu`, under the same registrable domain as the frontend.
- `CORS_ALLOWED_ORIGINS` must list exactly the frontend origin, with the scheme and no trailing slash.
- After the first sign-in, check that the browser stores the session cookie with `Secure` and `HttpOnly`, and that it is
  sent to `api.example.edu`.

## 4. MySQL

### 4.1 Create the database and user

On the hosted MySQL server, as an administrator:

```sql
CREATE DATABASE nexora_erp CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'nexora_app'@'%' IDENTIFIED BY '<strong password>';
GRANT ALL PRIVILEGES ON nexora_erp.* TO 'nexora_app'@'%';
```

Use the host restriction your provider recommends. Flyway creates the tables on first start.

### 4.2 Choose a MySQL host

Use a hosted MySQL 8.0 or later that lets the application user create triggers. Confirm this before deploying. Some
managed or MySQL-compatible services do not support triggers, and migration V2 will fail on them.

### 4.3 Trigger creation

Migration V2 creates triggers. If binary logging is on, MySQL needs `log_bin_trust_function_creators = 1`, or the user
needs the `SUPER` privilege, or the migration must run as an administrator. Check the provider's settings for the
equivalent. See [database/README.md](../database/README.md).

### 4.4 Demo data (once)

1. Run `database/seed/master_data.sql` against the hosted database.
2. Set `SEED_BENCHMARK_DATA=true` and `SEED_USER_PASSWORD` on the backend, and start it.
3. Wait for the first start to finish, then set `SEED_BENCHMARK_DATA=false` and remove `SEED_USER_PASSWORD`.

The seed does not change anything once it has run, but leaving the flag on is a risk. Also read
[benchmark-scenario.md](benchmark-scenario.md). Its figures differ from the brief.

## 5. Checklist after the first deploy

- [ ] `https://api.example.edu/api/health` returns `UP`.
- [ ] Flyway reports V1 to V11 applied in the backend log.
- [ ] `https://app.example.edu` loads, and sign-in works for one demo account.
- [ ] The session cookie is `HttpOnly`, `Secure`, and sent to the API domain.
- [ ] An unauthenticated call to `/api/customers` returns 401.
- [ ] Demo accounts use a password that is not stored anywhere in the repository.
- [ ] `COMPANY_GSTIN` and the seller details are the real ones before any real invoice is issued.

## 6. Known risks

- Free or low-cost tiers may sleep after inactivity, so the first request can be slow.
- The backend has not been load tested.
- Nothing has been deployed, so the cookie, CORS and migration behaviour above is expected, not observed.
