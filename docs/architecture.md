# NEXORA ERP: Architecture

NEXORA ERP is a manufacturing and audit system for a small South Indian packaged food
manufacturer. It produces murukku, mixture, chips, and sweets. It covers sales orders,
GST invoicing, raw material procurement, BOM-based production, inventory, production
costing, and accounting and audit reports.

## 1. Shape of the system

The system is a **modular monolith**. One Spring Boot application serves one API. One
React single-page application calls that API. One MySQL database holds the data. No
microservices and no Docker are used.

```
Browser (React + Vite)
        |  HTTPS / JSON, HttpOnly session cookie (SameSite=Strict)
        v
Spring Boot 3 backend  (com.nexora)
        |  JPA / Hibernate, JDBC
        v
MySQL 8 (nexora_erp)
```

Repository layout:

```
NEXORA-ERP/
  frontend/   React + Vite + Tailwind CSS SPA
  backend/    Spring Boot 3 / Java 21 / Maven
  database/   SQL scripts (schema bootstrap)
  docs/       Architecture and design notes
  README.md   Setup and run instructions
```

## 2. Backend layers

Each business module (sales, purchasing, inventory, production, accounting, reports)
follows the same layers. Packages are grouped by layer first. Module grouping is added
inside each layer when business modules arrive.

| Package       | Responsibility                                                         |
|---------------|------------------------------------------------------------------------|
| `controller`  | HTTP endpoints. Validates request DTOs and maps them to service calls. |
| `service`     | Business rules, transactions, and audit logging.                       |
| `repository`  | Spring Data JPA repositories. No business logic.                       |
| `entity`      | JPA entities. `BaseEntity` supplies id and audit timestamps.           |
| `dto`         | Request and response records. Entities never leave the service layer.  |
| `security`    | JWT creation and validation, and the authentication filter.            |
| `config`      | Spring configuration: security chain, CORS, JPA auditing.              |
| `exception`   | Domain exceptions and the global handler (RFC 7807 `ProblemDetail`).   |
| `enums`       | Domain enumerations (status, GST rate type, movement type, and so on). |
| `util`        | Stateless helpers.                                                     |

Dependency rule: controllers call services, services call repositories, and only services
hold `@Transactional` boundaries. Controllers never call repositories directly.

## 3. Cross-cutting decisions

| Concern             | Decision                                                                                  |
|---------------------|-------------------------------------------------------------------------------------------|
| Money               | `BigDecimal` everywhere. No `double` or `float` for amounts, rates, or quantities.        |
| Inventory           | Ledger-based. Every stock change is an append-only movement row. Balances are derived, never overwritten. |
| Transactions        | Inventory and production operations run in a single database transaction.                 |
| Audit trail         | Important business operations write audit records (who, what, when, before and after).     |
| API contract        | DTOs in and out. Errors use `ProblemDetail` (`application/problem+json`).                  |
| Authentication      | Stateless JWT. The token travels in an HttpOnly, SameSite=Strict session cookie. API clients may send it as a bearer header. Cookie-authenticated writes must send `X-Requested-With`. |
| Configuration       | Secrets and environment-specific values come from environment variables, never source code. |
| Timezone            | Timestamps are stored in UTC. The UI converts for display.                                |

## 4. Security

- `SecurityFilterChain` is stateless. Every endpoint except `GET /api/health` requires a valid JWT.
- `JwtTokenProvider` signs tokens with HMAC-SHA256. The secret comes from `JWT_SECRET` and must be at least 256 bits. The application refuses to start otherwise.
- `TokenResolver` finds the token in the `Authorization` header first, then in the session cookie. `JwtAuthenticationFilter` fills the `SecurityContext`.
- Login issues the token and the cookie. Logout revokes the token and clears the cookie. Failed sign-ins lock an account after a set number of attempts.

## 5. Frontend structure

```
frontend/src/
  assets/      Static images and icons
  components/  Reusable UI pieces
  layouts/     Page shells (header, navigation, content area)
  pages/       One component per route
  routes/      React Router route table
  services/    Axios client and one service module per backend area
  hooks/       Data-fetching and UI hooks
  context/     Application-wide React context (for example, authentication state)
  utils/       Formatting helpers (currency, dates)
  styles/      Tailwind entry stylesheet
```

Rules:

- Business data is fetched from the backend through `services/`. No mock APIs are used as permanent implementations.
- Business data is never written to `localStorage` or `sessionStorage`.
- The Vite dev server proxies `/api` to the backend, so the browser does not need CORS during development.

## 6. Delivered modules

Authentication and roles, master data, purchasing, the inventory ledger, production runs with BOM consumption and
variance, costing, sales orders, GST invoicing, dispatch, payments, reporting and audit, and the owner dashboard. Each
module's rules are in its note in this folder (for example `inventory.md`, `production.md`, `costing.md`).

## 7. Known limitations

- Spring Boot 3.5.16 is the final 3.x release. Upgrading to Spring Boot 4 is a separate decision.
- The architecture is validated by tests and a local run. It has not been deployed. See `deployment.md`.
- The sign-in token stays valid until it expires, even if an admin deactivates the user in between. Checking the active flag on each request is the planned fix.
- Schema changes go through Flyway migrations in `backend/src/main/resources/db/migration/`. See `database/README.md`.
