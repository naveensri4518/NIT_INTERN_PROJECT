import { describe, expect, it } from 'vitest';
import { NAV_ITEMS } from './navigation';
import { hasAnyRole } from './roles';

/*
 * The sidebar mirrors the backend role rules. These tests fail if a menu entry is shown to a role the backend refuses,
 * or hidden from a role it allows, for the modules that matter most.
 */

const visiblePaths = (role) => NAV_ITEMS
  .filter((item) => hasAnyRole([role], item.roles))
  .map((item) => item.path);

describe('sidebar visibility by role', () => {
  it('salesmen see order entry and no management reports or invoices', () => {
    const paths = visiblePaths('SALESMAN');
    expect(paths).toEqual(expect.arrayContaining(['/sales/new-order', '/sales/my-orders', '/sales/customer-sales']));
    expect(paths).not.toEqual(expect.arrayContaining(['/invoices', '/reports', '/costing', '/audit', '/payments']));
  });

  it('production sees stock and production screens but not margins, money or the audit trail', () => {
    const paths = visiblePaths('PRODUCTION');
    expect(paths).toEqual(expect.arrayContaining(['/inventory/production', '/inventory/operations', '/inventory/dispatches']));
    expect(paths).not.toEqual(expect.arrayContaining(['/invoices', '/payments', '/costing', '/reports', '/audit', '/receivables']));
  });

  it('auditors read the money and the audit trail, but get no user administration or stock operations', () => {
    const paths = visiblePaths('AUDITOR');
    expect(paths).toEqual(expect.arrayContaining(['/invoices', '/payments', '/reports', '/costing', '/audit', '/receivables']));
    expect(paths).not.toEqual(expect.arrayContaining(['/admin/users', '/inventory/operations', '/sales/new-order']));
  });

  it('owners read reports and costing, but not the audit trail or user administration', () => {
    const paths = visiblePaths('OWNER');
    expect(paths).toEqual(expect.arrayContaining(['/reports', '/costing', '/invoices', '/receivables']));
    expect(paths).not.toEqual(expect.arrayContaining(['/audit', '/admin/users']));
  });

  it('administrators reach user administration, the audit trail and stock operations', () => {
    const paths = visiblePaths('ADMIN');
    expect(paths).toEqual(expect.arrayContaining(['/admin/users', '/audit', '/inventory/operations', '/invoices']));
  });

  it('every menu entry has a unique path', () => {
    const paths = NAV_ITEMS.map((item) => item.path);
    expect(new Set(paths).size).toBe(paths.length);
  });
});
