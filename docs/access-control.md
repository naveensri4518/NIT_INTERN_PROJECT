# Access control

NEXORA ERP enforces access on the backend. The frontend hides pages a role cannot use, but that is only a
convenience. Every API call is checked again on the server, and the frontend cannot bypass those checks.

## Roles

| Role (authority)   | Who it is for                                                         |
|--------------------|-----------------------------------------------------------------------|
| `ROLE_SALESMAN`    | Creates sales orders. Sees only the orders they created.              |
| `ROLE_ADMIN`       | Approves or rejects orders, issues and cancels invoices, manages users and masters. |
| `ROLE_PRODUCTION`  | Maintains BOMs, raw and packaging materials, and stock adjustments. No invoice access. |
| `ROLE_AUDITOR`     | Read-only access to orders, invoices, stock, customers and the audit trail. |
| `ROLE_OWNER`       | Read-only access to orders, invoices, stock and customers. No audit trail. |

Roles are stored in the database (`roles`, `user_roles`). A user can hold more than one role. Access is the union
of their roles, and the order of permissions does not matter.

## Permission matrix

`✓` allowed, `own` only the caller's own records, `—` denied (HTTP 403). Anonymous callers get HTTP 401.

| Endpoint | SALESMAN | ADMIN | PRODUCTION | AUDITOR | OWNER |
|----------|:-------:|:-----:|:----------:|:-------:|:-----:|
| `POST /api/auth/register` (public) | ✓ | ✓ | ✓ | ✓ | ✓ |
| `POST /api/auth/login`, `GET /api/auth/me`, `POST /api/auth/logout`, `POST /api/auth/change-password` | ✓ | ✓ | ✓ | ✓ | ✓ |
| `GET /api/health` (public) | ✓ | ✓ | ✓ | ✓ | ✓ |
| `GET/POST/PUT /api/users` | — | ✓ | — | — | — |
| `GET /api/reference/units`, `GET /api/reference/product-categories` | ✓ | ✓ | ✓ | ✓ | ✓ |
| `POST /api/reference/units`, `POST /api/reference/product-categories` | — | ✓ | — | — | — |
| `GET /api/customers` | ✓ | ✓ | — | ✓ | ✓ |
| `POST/PUT /api/customers` | ✓ | ✓ | — | — | — |
| `GET /api/suppliers` | — | ✓ | ✓ | ✓ | ✓ |
| `POST/PUT /api/suppliers` | — | ✓ | — | — | — |
| `GET /api/products` | ✓ | ✓ | ✓ | ✓ | ✓ |
| `POST/PUT /api/products` | — | ✓ | — | — | — |
| `GET /api/raw-materials`, `GET /api/packaging-materials` | — | ✓ | ✓ | ✓ | ✓ |
| `POST/PUT /api/raw-materials`, `POST/PUT /api/packaging-materials` | — | ✓ | ✓ | — | — |
| `GET /api/boms`, `GET /api/boms/{id}` | — | ✓ | ✓ | ✓ | ✓ |
| `POST /api/boms`, `POST /api/boms/{id}/activate` | — | ✓ | ✓ | — | — |
| `GET /api/inventory/balances`, `GET /api/inventory/movements` | — | ✓ | ✓ | ✓ | ✓ |
| `POST /api/inventory/adjustments` | — | ✓ | ✓ | — | — |
| `GET /api/audit-logs` | — | ✓ | — | ✓ | — |
| `GET /api/sales-orders`, `GET /api/sales-orders/{id}` | own | ✓ | — | ✓ | ✓ |
| `POST /api/sales-orders` | ✓ | ✓ | — | — | — |
| `POST /api/sales-orders/{id}/approve`, `/reject` | — | ✓ | — | — | — |
| `GET /api/invoices`, `GET /api/invoices/{id}` | — | ✓ | — | ✓ | ✓ |
| `POST /api/invoices`, `POST /api/invoices/{id}/cancel` | — | ✓ | — | — | — |

Notes on the matrix:

- **Salesman order visibility.** A salesman who asks for another salesman's order gets HTTP 404, not 403, so order
  numbers cannot be probed. A user with a salesman role and another read role (for example auditor) sees all orders.
- **Approval.** Only an administrator approves or rejects an order. Salesmen create drafts only, so they cannot approve
  their own orders.
- **Invoices.** Production has no access at all. Auditors and owners read invoices but cannot change them.
- **Price integrity.** Order prices and GST rates come from the product master on the server. The client cannot set them.

## How the checks are enforced

Each protected endpoint has two checks:

1. A controller rule, `@PreAuthorize(Access.X)`, with the expressions in `security/Access.java`. The matrix is defined
   in one file.
2. A service rule on the same methods, so a call that bypasses the controller is still checked. Salesman ownership is
   checked in `SalesOrderService`, because it depends on the data and not only on the role.

Tests in `backend/src/test/java/com/nexora/integration/` run each role against each endpoint:
`RolePermissionMatrixTest` covers the table above, and `BusinessAuthorizationTest` covers ownership and the invoice
rules. `AuthenticationFlowTest` covers sign-in, lockout, token handling and sessions.

## Authentication design

**Tokens.** Login issues an HS256 JSON Web Token signed with `JWT_SECRET`. It carries the subject (username), a unique
ID (`jti`), a token version (`tv`), and the issue and expiry times. Lifetime defaults to 60 minutes (`JWT_EXPIRATION_MINUTES`).
Roles are not in the token. Each request loads the user's roles and status from the database.

**Session cookie.** The browser receives the token as an `HttpOnly` cookie named `NEXORA_SESSION`. Scripts cannot read it,
and the cookie is set with `SameSite=Strict` and `Path=/`. `Secure` is on by default. Set `AUTH_COOKIE_SECURE=false`
only for plain-HTTP local development. API clients can send the same token in `Authorization: Bearer`.

**Cross-site request forgery.** A cookie-authenticated request that changes data must send the `X-Requested-With`
header. The browser cannot send that header cross-site without a CORS preflight, which the server refuses for other
origins. Requests that use a bearer header are not affected.

**Checks on every request.** The authentication filter rejects a token if:

- its `jti` is on the revocation list (after logout);
- the account is missing or inactive;
- its token version no longer matches the account (after a password change or admin password reset);
- the signature is wrong, or the token is malformed or expired.

**Logout** revokes the current token only. Other sessions of the same user keep working until they expire. Revoked
IDs are purged after the token would have expired anyway.

**Password change** (`POST /api/auth/change-password`) requires the current password, and it ends every session of the
user, including the one making the request. The user must sign in again.

**Role and status changes** take effect on the next request, with no sign-in needed. An administrator who deactivates an
account ends that user's access immediately.

**Passwords** are hashed with BCrypt (cost 12). The policy is at least 10 characters with a letter and a digit. The
backend never returns hashes.

**Brute-force protection.** After 5 failed sign-ins, the account is locked for 15 minutes, even for the correct password.
Settings: `AUTH_MAX_FAILED_ATTEMPTS` and `AUTH_LOCKOUT_MINUTES`. Lockouts are recorded in the audit trail.

## Account creation

- **Public registration** (`POST /api/auth/register`) creates an inactive account with no roles. The request body has no
  role field, and any `roles` value the caller sends is ignored. The account cannot sign in until an administrator
  approves it.
- **Administrator-created accounts** (`POST /api/users`) take roles explicitly. Only administrators can call this endpoint.
- **Self-protection.** An administrator cannot deactivate their own account or remove their own administrator role.
  That rule prevents an accidental lockout.

## Known limits

- No rate limit on the public registration endpoint. Add one at the reverse proxy before production use.
- Login lockout is per account. It does not throttle many usernames from one address.
- The frontend keeps the user profile in memory only, so a page reload asks the server who is signed in. It does not
  store credentials or tokens in browser storage.
