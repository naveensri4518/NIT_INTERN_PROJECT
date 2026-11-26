import { useEffect, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { NAV_ITEMS } from '../config/navigation';
import { ROLE_LABELS, primaryRole, hasAnyRole } from '../config/roles';
import { appConfig } from '../config/env';

const linkClass = ({ isActive }) =>
  `block rounded-md px-3 py-2 text-sm font-medium ${
    isActive ? 'bg-orange-50 text-orange-800' : 'text-stone-600 hover:bg-stone-100 hover:text-stone-900'
  }`;

/**
 * Application frame: header, role-filtered sidebar, and the page outlet. The sidebar is built from the signed-in
 * user's roles, so each role sees only its own modules.
 */
export default function AppShell() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [menuOpen, setMenuOpen] = useState(false);
  const [accountOpen, setAccountOpen] = useState(false);

  // Close the mobile menu after navigation.
  useEffect(() => {
    setMenuOpen(false);
    setAccountOpen(false);
  }, [location.pathname]);

  const items = NAV_ITEMS.filter((item) => hasAnyRole(user.roles, item.roles));
  const role = primaryRole(user.roles);

  const handleSignOut = async () => {
    await logout();
    navigate('/login', { replace: true });
  };

  return (
    <div className="min-h-screen bg-stone-50 text-stone-900">
      <header className="sticky top-0 z-20 border-b border-stone-200 bg-white">
        <div className="flex h-14 items-center justify-between px-4 sm:px-6">
          <div className="flex items-center gap-3">
            <button
              type="button"
              className="rounded-md p-2 text-stone-600 hover:bg-stone-100 lg:hidden"
              aria-label="Toggle navigation"
              aria-expanded={menuOpen}
              onClick={() => setMenuOpen((open) => !open)}
            >
              <span className="block h-0.5 w-5 bg-current" />
              <span className="mt-1 block h-0.5 w-5 bg-current" />
              <span className="mt-1 block h-0.5 w-5 bg-current" />
            </button>
            <span className="text-base font-semibold tracking-tight text-orange-700">{appConfig.appName}</span>
            <span className="hidden text-xs text-stone-500 md:inline">{appConfig.tagline}</span>
          </div>

          <div className="relative">
            <button
              type="button"
              className="flex items-center gap-2 rounded-md px-2 py-1 text-sm hover:bg-stone-100"
              aria-haspopup="menu"
              aria-expanded={accountOpen}
              onClick={() => setAccountOpen((open) => !open)}
            >
              <span className="flex h-8 w-8 items-center justify-center rounded-full bg-orange-100 font-semibold text-orange-800">
                {user.fullName?.charAt(0)?.toUpperCase() ?? '?'}
              </span>
              <span className="hidden text-left sm:block">
                <span className="block font-medium leading-tight">{user.fullName}</span>
                <span className="block text-xs text-stone-500">{ROLE_LABELS[role] ?? 'No role'}</span>
              </span>
            </button>
            {accountOpen && (
              <div role="menu" className="absolute right-0 mt-2 w-64 rounded-lg border border-stone-200 bg-white p-3 shadow-lg">
                <p className="text-sm font-medium">{user.fullName}</p>
                <p className="text-xs text-stone-500">{user.email}</p>
                <p className="mt-2 text-xs text-stone-600">
                  Roles: {user.roles.map((r) => ROLE_LABELS[r] ?? r).join(', ') || 'none'}
                </p>
                <button
                  type="button"
                  role="menuitem"
                  onClick={handleSignOut}
                  className="mt-3 w-full rounded-md border border-stone-300 px-3 py-2 text-sm font-medium hover:bg-stone-50"
                >
                  Sign out
                </button>
              </div>
            )}
          </div>
        </div>
      </header>

      <div className="flex">
        {menuOpen && (
          <div className="fixed inset-0 z-10 bg-stone-900/30 lg:hidden" onClick={() => setMenuOpen(false)} aria-hidden="true" />
        )}
        <aside
          className={`fixed inset-y-14 left-0 z-20 w-60 overflow-y-auto border-r border-stone-200 bg-white p-4 transition-transform lg:sticky lg:top-14 lg:z-0 lg:h-[calc(100vh-3.5rem)] lg:translate-x-0 ${
            menuOpen ? 'translate-x-0' : '-translate-x-full'
          }`}
          aria-label="Main navigation"
        >
          <p className="mb-2 px-3 text-xs font-semibold uppercase tracking-wide text-stone-400">
            {ROLE_LABELS[role] ?? 'Workspace'}
          </p>
          <nav className="space-y-1">
            {items.map((item) => (
              <NavLink key={item.path} to={item.path} className={linkClass}>
                {item.label}
              </NavLink>
            ))}
          </nav>
        </aside>

        <main className="min-w-0 flex-1 px-4 py-6 sm:px-8">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
