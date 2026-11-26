# NEXORA ERP

NEXORA ERP is a manufacturing and audit system for a small South Indian packaged food maker that produces murukku,
mixture, chips and sweets. It was built for the Centre for Digital Infrastructure, NIT Tiruchirappalli, as the
benchmark brief for an internship project.

Status: the application runs locally and passes its automated tests. It has not been deployed to any public host.
See [docs/deployment.md](docs/deployment.md) for the hosting plan.

## Business problem

A small manufacturer tracks sales orders, GST invoices, raw material purchases, production and stock in separate
notebooks and spreadsheets. Stock often disagrees with what was produced. Yield losses and extra material use are
found months late, and nobody can say what one packet costs. Invoice and GST figures are reconstructed by hand at
the end of each month.

NEXORA ERP keeps these in one database. Every stock change is a ledger row, every production run compares planned
against actual use, and every invoice carries its GST split. Reports and exports come straight from the same data.

## Features

| Area | What the system does |
|------|----------------------|
| Access control | Login with HttpOnly session cookie, five roles (admin, salesman, production, auditor, owner), account lockout after repeated failures, audit of every change. |
| Master data | Customers, suppliers, products and categories, raw and packaging materials, units, price lists, bills of materials (BOMs). |
| Purchasing | Supplier purchase with GST, goods receipt that posts to the stock ledger. |
| Inventory | Append-only stock ledger, balance views, stock adjustments, reconciliation against physical counts, unit conversions. |
| Production | Production runs from a BOM with planned quantities, wastage allowance, actual usage, yield and consumption variance alerts, cost of the run. |
| Costing | Weighted average valuation of materials, cost per packet, margin per packet, cost snapshots at run completion. |
| Sales | Sales orders with price lookup, stock availability check, approval (refused when stock is short), rejection, partial lines. |
| Invoicing | GST tax invoices in the financial year numbering `INV/{FY}/{0000}`, CGST and SGST for in-state supply, IGST for inter-state, PDF invoice, credit notes. |
| Dispatch and payments | Dispatch against an invoice (stock is reduced once), payments with allocation to invoices, outstanding and receivables ageing. |
| Reports | Sixteen monthly and period reports (sales, GST registers and GSTR-3B summary, stock, production, costing, receivables, collections), exported as CSV, Excel or PDF. Restricted to admin, auditor and owner. |
| Audit trail | Who changed what, when, with before and after values. Audit rows cannot be edited or deleted (database triggers). |
| Owner dashboard | Cards and charts (Recharts) for sales, receivables, stock value, production, and alerts. Numbers come from the server. |

## Technology stack

| Layer | Technology |
|-------|------------|
| Frontend | React 19, Vite 8, Tailwind CSS 4, React Router 7, Axios, Recharts 3 |
| Backend | Java 21, Spring Boot 3.5.16 (Web, Security, Data JPA, Validation), Maven wrapper |
| Authentication | JWT (JJWT), delivered as an HttpOnly cookie |
| Database | MySQL 8.x, schema managed by Flyway (V1 to V11) |
| Documents | OpenPDF (invoice PDFs), Apache POI (Excel reports) |
| Tests | JUnit 5 and Spring Boot Test (backend), Vitest and Testing Library (frontend) |

Docker is not used anywhere in this project.

## Architecture

NEXORA ERP is a modular monolith. One Spring Boot application serves one JSON API. One React single-page app calls
that API. One MySQL database holds all business data.

```
Browser (React SPA)
   |  HTTPS, JSON. Session cookie (HttpOnly, SameSite=Strict)
   v
Spring Boot API  (controller -> service -> repository)
   |  JPA / Hibernate (ddl-auto=validate), Flyway migrations
   v
MySQL 8  (nexora_erp)
```

Backend packages follow the layers controller, service, repository, entity, dto, security, config, exception.
Controllers never call repositories. Only services hold transaction boundaries. Money is `BigDecimal` throughout.
The design is explained in [docs/design-note.md](docs/design-note.md) and [docs/architecture.md](docs/architecture.md).

## Folder structure

```
NEXORA-ERP/
  README.md                  This file
  render.yaml                Render Blueprint for the frontend (static site)
  .gitignore                 Keeps secrets, build output and dependencies out of Git
  backend/
    pom.xml, mvnw, mvnw.cmd  Maven project and wrapper
    .env.example             Template for backend environment variables
    src/main/java/com/nexora Application code (controller, service, entity, security, ...)
    src/main/resources/
      application.yml        Configuration. Secrets come from environment variables
      db/migration/          Flyway migrations V1 to V11
    src/test/java/           Integration and unit tests (156 backend tests)
  frontend/
    package.json, vite.config.js
    .env.example             Template for frontend environment variables
    src/                     React code (pages, components, services, config, utils)
  database/
    schema/001_create_database.sql   Creates the database (run once as an administrator)
    seed/master_data.sql             Master records for the benchmark scenario
    README.md                        Database notes and the trigger setting
  docs/
    design-note.md           Architecture, ER model, ledger, costing, GST logic
    benchmark-results.md     Expected versus actual benchmark results
    benchmark-scenario.md    What the demo seed loads
    demo-script.md           Eight-minute demo plan
    deployment.md            Frontend and backend deployment
    (module notes)           access-control, inventory, production, costing, invoicing, sales, reporting, dashboard
```

## Prerequisites

| Tool | Version | Check |
|------|---------|-------|
| JDK | 21 | `java -version` |
| Node.js | 20.19 or newer, or 22.12 or newer | `node -v` |
| npm | 10 or newer (ships with Node) | `npm -v` |
| MySQL | 8.0 or newer | `mysql --version` |
| Git | 2.x | `git --version` |

Maven is not required. The `mvnw.cmd` (Windows) and `mvnw` (macOS and Linux) wrappers download the right Maven version.

## Installation

### 1. Clone the repository

```powershell
git clone <repository-url> NEXORA-ERP
cd NEXORA-ERP
```

### 2. Create the database and application user

Run the bootstrap script once as a MySQL administrator. It creates the `nexora_erp` database with utf8mb4.

```powershell
mysql -u root -p < database\schema\001_create_database.sql
```

Then create the application user. Replace the placeholder with a strong password you choose. Do not store it in the repository.

```sql
CREATE USER 'nexora_app'@'localhost' IDENTIFIED BY '<choose-a-strong-password>';
GRANT ALL PRIVILEGES ON nexora_erp.* TO 'nexora_app'@'localhost';
GRANT ALL PRIVILEGES ON nexora_erp_test.* TO 'nexora_app'@'localhost';  -- only if you run the tests
FLUSH PRIVILEGES;
```

### 3. Allow trigger creation (required)

The migrations create audit and ledger triggers. MySQL refuses to create triggers when binary logging is on, unless
this server setting is enabled. Run this once as an administrator:

```sql
SET GLOBAL log_bin_trust_function_creators = 1;
```

The setting does not persist across a server restart unless you also add `log_bin_trust_function_creators=1` to
the MySQL configuration file. Without it, the backend fails at migration V2 with error 1419. See
[database/README.md](database/README.md) for the other options.

### 4. Set the backend environment

Spring Boot does not read `.env` files. Set the variables in the shell that starts the backend.

```powershell
$env:DB_URL      = "jdbc:mysql://localhost:3306/nexora_erp"
$env:DB_USERNAME = "nexora_app"
$env:DB_PASSWORD = "<the password you set in step 2>"
$env:JWT_SECRET  = "<at least 32 random characters>"
$env:AUTH_COOKIE_SECURE = "false"      # plain HTTP on localhost only
```

Generate a signing key in PowerShell with:

```powershell
[Convert]::ToBase64String((1..48 | ForEach-Object { Get-Random -Maximum 256 }))
```

The full variable list is in [backend/.env.example](backend/.env.example). The required ones are `DB_PASSWORD` and
`JWT_SECRET`. The backend refuses to start without them.

### 5. Load the benchmark data (optional, recommended for the demo)

The demo accounts and opening stock are loaded by the backend on an empty database. Run the master data script first:

```powershell
mysql -u nexora_app -p nexora_erp < database\seed\master_data.sql
```

Then start the backend with these two variables set, before running it for the first time:

```powershell
$env:SEED_BENCHMARK_DATA = "true"
$env:SEED_USER_PASSWORD  = "<a password of at least 10 characters for the demo accounts>"
```

The seed is safe to re-run. Existing accounts are left alone, and an item that already has stock movements gets no
opening balance. The seeded quantities and prices differ from the brief. See
[docs/benchmark-scenario.md](docs/benchmark-scenario.md) and [docs/benchmark-results.md](docs/benchmark-results.md).

## Backend startup

From the `backend` folder:

```powershell
cd backend
.\mvnw.cmd -B clean package -DskipTests
java -jar target\nexora-erp-backend-0.1.0-SNAPSHOT.jar
```

Or run it through Maven during development:

```powershell
.\mvnw.cmd spring-boot:run
```

Flyway creates the schema on the first start. Check the backend at `http://localhost:8080/api/health`, which should
return `{"status":"UP", ...}`. Every other `/api` endpoint returns 401 without a signed-in session.

## Frontend startup

In a second terminal, from the `frontend` folder:

```powershell
cd frontend
npm ci
npm run dev
```

Open `http://localhost:5173`. In development, Vite forwards `/api` requests to `http://localhost:8080`, so the browser
sees one origin and no CORS setup is needed. To change the backend address, set `VITE_BACKEND_URL` (see
[frontend/.env.example](frontend/.env.example)).

To build the production bundle:

```powershell
npm run build        # output in frontend/dist
npm run test         # 19 frontend tests, Vitest
```

## Running the tests

The backend tests use a separate database, `nexora_erp_test`. The test profile defaults to port 3307. Set
`TEST_DB_URL` to change it.

```powershell
cd backend
$env:TEST_DB_PASSWORD = "<the nexora_app password>"
$env:JWT_SECRET       = "<at least 32 characters>"
.\mvnw.cmd -B test
```

The run covers 156 backend tests. The NIT benchmark test is `NitEndToEndBenchmarkTest`. Results are recorded in
[docs/benchmark-results.md](docs/benchmark-results.md).

## Test credentials

No passwords are stored in this repository. The benchmark seed creates five accounts, and the password is the value
you set in `SEED_USER_PASSWORD`.

| Username | Role | Can do |
|----------|------|--------|
| `admin` | ADMIN | Everything, including user accounts, invoicing, payments and reports |
| `salesman` | SALESMAN | Create and view its own sales orders, customer sales |
| `production` | PRODUCTION | Production runs, purchases, stock operations, dispatches |
| `auditor` | AUDITOR | Read-only reports, invoices, payments, audit trail |
| `owner` | OWNER | Owner dashboard and reports |

The seed sets each account's email to `<username>@nexora.local`. The benchmark needs two salesmen. The seed creates
one, so the admin creates a second salesman account under Admin, User accounts.

## API overview

All endpoints are under `/api`. Responses are JSON. Errors use RFC 7807 `application/problem+json`. Business
endpoints need a signed-in session cookie. Write requests from the browser also send `X-Requested-With`.

| Area | Base path | Main operations |
|------|-----------|-----------------|
| Health | `/api/health` | Status (public) |
| Authentication | `/api/auth` | login, logout, me, register, change-password |
| Users (admin) | `/api/users` | list, create, update, activate, deactivate |
| Master data | `/api/customers`, `/api/suppliers`, `/api/products`, `/api/raw-materials`, `/api/packaging-materials`, `/api/price-lists`, `/api/reference` | list, read, create, update, activate, deactivate |
| Bills of materials | `/api/boms` | create versions, activate, deactivate |
| Purchasing | `/api/purchases` | create, receive, cancel |
| Inventory | `/api/inventory` | balances, summary, ledger, adjustments, reconciliations, sales returns |
| Production | `/api/production-runs`, `/api/production-settings`, `/api/costing` | preview, create, start, complete, cancel, report, cost, runs and products costing |
| Sales orders | `/api/sales-orders`, `/api/sales` | create, update lines, availability, approve, reject; customer and product sales |
| Invoices | `/api/invoices` | issue from an approved order, cancel, credit note, PDF |
| Dispatch | `/api/dispatches` | create against an invoice, read, open invoices, remaining |
| Payments | `/api/payments`, `/api/receivables` | record, allocate, void; customer statement |
| Reports | `/api/reports/{slug}`, `/api/reports/{slug}/export` | 16 reports, export as CSV, Excel or PDF |
| Dashboard | `/api/dashboard` | owner dashboard figures for a date range |
| Audit | `/api/audit-logs/trail` | filtered audit trail |

The full list of endpoints is in the controllers under `backend/src/main/java/com/nexora/controller`.

## Implemented requirements

| Requirement | Status | Evidence |
|-------------|--------|----------|
| User authentication and role-based access | Implemented | `RolePermissionMatrixTest`, `AuthenticationFlowTest` |
| Customer and product creation | Implemented | Master data modules, `InputValidationQaTest` |
| Purchase receipt posts to stock | Implemented | `NitEndToEndBenchmarkTest` step 1 |
| BOM creation and production run | Implemented | `NitEndToEndBenchmarkTest` step 2 |
| Stock updates and production variance | Implemented | `ProductionVarianceTest`, benchmark test |
| Sales order, approval, shortage refusal | Implemented | `SalesOrderBenchmarkTest`, benchmark steps 4 to 6 |
| GST invoice generation (CGST, SGST, IGST) | Implemented | `GstRulesTest`, benchmark step 5 |
| Dispatch reduces finished goods once | Implemented | Benchmark step 5 and rollback checks |
| Payment recording and allocation | Implemented | Benchmark step 7, overpayment rejected |
| Cost per packet | Implemented | `ProductCostingTest`, benchmark |
| Monthly reports and Excel, PDF, CSV exports | Implemented | `ReportVerificationTest`, `ReportExporterTest` |
| Failed transactions roll back | Implemented | Rollback checks in the benchmark test |
| Unauthorized users blocked | Implemented | `RolePermissionMatrixTest` |
| Duplicate invoice numbering prevented | Implemented | `ConcurrencyAndIntegrityTest` |
| Audit trail with before and after values | Implemented | `V11__audit_values.sql`, reporting tests |

The QA pass is described in [docs/qa-report.md](docs/qa-report.md).

## Benchmark calculations

The brief gives the purchase, production and sales quantities. The expected balances need opening stock, which the
brief does not list. See the assumptions below. Actual results from the automated benchmark run are in
[docs/benchmark-results.md](docs/benchmark-results.md). Headline figures:

| Measure | Value |
|---------|-------|
| Flour balance after purchase and production | 120 kg |
| Oil balance after production | 19.5 L |
| Pouches / cartons remaining | 306 / 21 |
| Finished goods after production / after Retailer A dispatch | 238 / 88 packets |
| Yield variance | −6.00% (188 good of 200 expected) |
| Oil consumption variance | +5.00% (10.5 L used against 10 L planned) |
| Retailer A invoice | Taxable ₹7,500.00, CGST ₹187.50, SGST ₹187.50, total ₹7,875.00 |
| Outstanding after ₹4,000 payment | ₹3,875.00 |
| Distributor B shortage | 32 packets (120 ordered, 88 available) |
| Cost per packet | ₹31.1436 (total run cost ₹5,855.00 ÷ 188) |

## Known limitations

- **Not deployed.** The hosting plan is documented. No live deployment has been performed or verified.
- **Backend host.** Render has no native Java runtime, and this project does not use Docker. The backend needs a host with native Java and Maven build support, which has not been verified in a live deploy.
- **Cookie and domain.** The session cookie is SameSite=Strict. The frontend and backend must share a registrable domain
  (for example `app.example.edu` and `api.example.edu`), or login fails across sites.
- **Demo data differs from the brief.** The seed loads opening stock that differs from the NIT benchmark test. See
  [docs/benchmark-results.md](docs/benchmark-results.md) section 3.
- **Seeded BOM differs from the brief.** `MUR-THN-200` has a batch output of 400 packets. The brief uses 200.
- **Single company profile.** Invoice seller details come from environment variables. The default GSTIN is a
  format-valid placeholder and must be replaced before issuing real invoices.
- **Validation before authorization.** A request from a user without the required role that has an incomplete body
  receives 400, not 403. Valid requests from unauthorized users are refused correctly.
- **GST returns.** GSTR-3B figures are informational summaries. Nothing is filed with the GST portal.
- **Token revocation.** A deactivated user keeps a valid token until it expires. Checking the active flag on each
  request is the planned fix.
- **Scale.** Tested with the benchmark data and concurrency tests. It has not been load tested.

## Assumptions

- The brief does not state opening balances. The benchmark test uses flour 100 kg at ₹42/kg, oil 30 L at ₹140/L,
  spice mix 10 kg at ₹200/kg, pouches 500 at ₹2.50, cartons 30 at ₹15, and finished goods 50 packets. These values
  reproduce the brief's expected balances.
- Retailer A pays ₹50 per packet in the benchmark test, which gives the brief's taxable value of ₹7,500 for 150 packets.
  The seeded Murukku (Thenkuzhal) 200 g product sells at ₹95 per packet, so the seeded demo totals differ.
- GST is 5% on Murukku, split 2.5% CGST and 2.5% SGST for an in-state customer. This follows from the brief's CGST and SGST figures.
- Distributor B is in Karnataka (state code 29), so its invoices carry IGST.
- Yield and consumption tolerances are set per production run. The benchmark uses the values in the test.
- Financial year runs April to March.
- The seller state is Tamil Nadu (code 33). Change `COMPANY_STATE_CODE` if the manufacturer is elsewhere.

## Deployment

See [docs/deployment.md](docs/deployment.md) for the frontend (Render static site, configured in `render.yaml`) and the
backend (a Java host, with environment variables and a build command). The two parts are documented separately.

## Licence and attribution

This project is an internship deliverable. Add a licence before publishing the repository.
