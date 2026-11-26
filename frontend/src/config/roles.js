// Role codes match the backend enum (RoleCode). The backend sends them without the ROLE_ prefix.

export const ROLES = Object.freeze({
  SALESMAN: 'SALESMAN',
  ADMIN: 'ADMIN',
  PRODUCTION: 'PRODUCTION',
  AUDITOR: 'AUDITOR',
  OWNER: 'OWNER',
});

export const ALL_ROLES = Object.values(ROLES);

export const ROLE_LABELS = {
  SALESMAN: 'Salesman',
  ADMIN: 'Administrator',
  PRODUCTION: 'Production',
  AUDITOR: 'Auditor',
  OWNER: 'Owner',
};

export const ROLE_DESCRIPTIONS = {
  SALESMAN: 'Create sales orders and follow the status of your own orders.',
  ADMIN: 'Approve orders, issue and cancel invoices, and manage user accounts.',
  PRODUCTION: 'Maintain bills of materials, raw materials and stock. Read-only access to invoices is not available.',
  AUDITOR: 'Read-only access to orders, invoices, stock and the audit trail.',
  OWNER: 'Read-only access to business records and stock.',
};

// When a user holds several roles, the dashboard uses the first role in this list.
const ROLE_PRIORITY = [ROLES.ADMIN, ROLES.OWNER, ROLES.AUDITOR, ROLES.PRODUCTION, ROLES.SALESMAN];

export function primaryRole(roles = []) {
  return ROLE_PRIORITY.find((role) => roles.includes(role)) ?? null;
}

/** True when the user holds at least one of the allowed roles. An empty allow-list means any signed-in user. */
export function hasAnyRole(userRoles = [], allowed = []) {
  return allowed.length === 0 || allowed.some((role) => userRoles.includes(role));
}
