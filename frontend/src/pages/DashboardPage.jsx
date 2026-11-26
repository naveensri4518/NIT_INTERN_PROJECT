import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { NAV_ITEMS } from '../config/navigation';
import { ROLE_DESCRIPTIONS, ROLE_LABELS, ROLES, primaryRole, hasAnyRole } from '../config/roles';
import PageHeader from '../components/ui/PageHeader';
import OwnerDashboard from './dashboard/OwnerDashboard';

/** The owner dashboard for management roles. Sales and production users land on their module list. */
export default function DashboardPage() {
  const { user } = useAuth();
  if (hasAnyRole(user.roles, [ROLES.ADMIN, ROLES.OWNER, ROLES.AUDITOR])) {
    return <OwnerDashboard />;
  }
  return <ModuleLanding />;
}

/**
 * Landing page for sales and production users. Shows the user's role and the modules that role can open. Each link leads
 * to a page whose data the backend checks separately.
 */
function ModuleLanding() {
  const { user } = useAuth();
  const role = primaryRole(user.roles);
  const modules = NAV_ITEMS.filter((item) => item.path !== '/dashboard' && hasAnyRole(user.roles, item.roles));

  return (
    <section className="space-y-6">
      <PageHeader
        title={`Welcome, ${user.fullName}`}
        description={role ? `${ROLE_LABELS[role]} dashboard. ${ROLE_DESCRIPTIONS[role]}` : 'Your account has no role yet.'}
      />

      {user.roles.length === 0 && (
        <p className="rounded-lg border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
          An administrator has not assigned a role to your account yet. You cannot use the application until one is assigned.
        </p>
      )}

      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
        {modules.map((item) => (
          <Link
            key={item.path}
            to={item.path}
            className="rounded-xl border border-stone-200 bg-white p-5 shadow-sm transition-colors hover:border-orange-300 hover:bg-orange-50/40"
          >
            <p className="text-sm font-semibold text-stone-900">{item.label}</p>
            <p className="mt-1 text-xs text-stone-500">Open {item.label.toLowerCase()}</p>
          </Link>
        ))}
      </div>
    </section>
  );
}
