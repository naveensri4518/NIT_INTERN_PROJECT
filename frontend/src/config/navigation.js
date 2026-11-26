import { ROLES } from './roles';
import { MASTER_MODULES } from './masterModules';

const { SALESMAN, ADMIN, PRODUCTION, AUDITOR, OWNER } = ROLES;
const EVERYONE = [SALESMAN, ADMIN, PRODUCTION, AUDITOR, OWNER];

/**
 * Sidebar and route definitions. `roles` lists who may open the page. The backend enforces the same rules on every
 * API call. This list only decides what is shown, and an item hidden here still fails on the server.
 *
 * Master data pages come from config/masterModules.js. Their read roles decide the menu entry. Routes are mapped to
 * components in routes/AppRoutes.jsx.
 */
export const NAV_ITEMS = [
  { path: '/dashboard', label: 'Dashboard', roles: EVERYONE },

  { path: '/sales/new-order', label: 'New order', roles: [SALESMAN] },
  { path: '/sales/my-orders', label: 'My orders', roles: [SALESMAN] },
  { path: '/orders', label: 'Incoming orders', roles: [ADMIN, AUDITOR, OWNER] },
  { path: '/sales/customer-sales', label: 'Customer sales', roles: [SALESMAN, ADMIN, AUDITOR, OWNER] },
  { path: '/invoices', label: 'Invoices', roles: [ADMIN, AUDITOR, OWNER] },
  { path: '/payments', label: 'Payments', roles: [ADMIN, AUDITOR, OWNER] },
  { path: '/receivables', label: 'Receivables', roles: [ADMIN, AUDITOR, OWNER] },
  { path: '/costing', label: 'Costing', roles: [ADMIN, AUDITOR, OWNER] },

  ...MASTER_MODULES.map((module) => ({ path: module.path, label: module.title, roles: module.roles.read })),

  { path: '/inventory/balances', label: 'Stock summary', roles: [ADMIN, PRODUCTION, AUDITOR, OWNER] },
  { path: '/inventory/ledger', label: 'Stock ledger', roles: [ADMIN, PRODUCTION, AUDITOR, OWNER] },
  { path: '/inventory/purchases', label: 'Purchases', roles: [ADMIN, PRODUCTION, AUDITOR, OWNER] },
  { path: '/inventory/production', label: 'Production runs', roles: [ADMIN, PRODUCTION, AUDITOR, OWNER] },
  { path: '/inventory/production-report', label: 'Production report', roles: [ADMIN, PRODUCTION, AUDITOR, OWNER] },
  { path: '/inventory/dispatches', label: 'Dispatches', roles: [ADMIN, PRODUCTION, AUDITOR, OWNER] },
  { path: '/inventory/operations', label: 'Stock operations', roles: [ADMIN, PRODUCTION] },
  { path: '/admin/users', label: 'User accounts', roles: [ADMIN] },
  { path: '/reports', label: 'Reports', roles: [ADMIN, AUDITOR, OWNER] },
  { path: '/audit', label: 'Audit trail', roles: [ADMIN, AUDITOR] },
];
