import { useEffect, useState } from 'react';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import { useAuth } from '../../context/AuthContext';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import StatusBadge from '../../components/ui/StatusBadge';
import { ALL_ROLES, ROLE_LABELS } from '../../config/roles';

/**
 * Account administration. Public access requests arrive inactive with no role. Here an administrator assigns a role
 * and activates the account, or deactivates an existing one. The backend blocks an administrator from removing their
 * own access.
 */
export default function UsersPage() {
  const { user: me } = useAuth();
  const [state, setState] = useState({ loading: true, users: [], error: '' });
  const [roleChoice, setRoleChoice] = useState({});
  const [message, setMessage] = useState({ tone: 'info', text: '' });
  const [busyId, setBusyId] = useState(null);
  const [reloadToken, setReloadToken] = useState(0);

  useEffect(() => {
    let active = true;
    apiClient.get('/users', { params: { size: 100, sort: 'username' } })
      .then(({ data }) => {
        if (active) setState({ loading: false, users: data.content ?? [], error: '' });
      })
      .catch((error) => {
        if (active) setState({ loading: false, users: [], error: toApiError(error).message });
      });
    return () => {
      active = false;
    };
  }, [reloadToken]);

  const save = async (target, roles, active, successText) => {
    setBusyId(target.id);
    setMessage({ tone: 'info', text: '' });
    try {
      await apiClient.put(`/users/${target.id}`, {
        fullName: target.fullName,
        email: target.email,
        password: null,
        roles,
        active,
      });
      setMessage({ tone: 'success', text: successText });
      setReloadToken((token) => token + 1);
    } catch (error) {
      setMessage({ tone: 'error', text: toApiError(error).message });
    } finally {
      setBusyId(null);
    }
  };

  const approve = (target) => {
    const role = roleChoice[target.id] ?? ALL_ROLES[0];
    save(target, [role], true, `${target.username} approved as ${ROLE_LABELS[role]}.`);
  };

  const deactivate = (target) => {
    if (!window.confirm(`Deactivate ${target.username}? They will lose access immediately.`)) return;
    save(target, target.roles.length ? target.roles : [ALL_ROLES[0]], false, `${target.username} deactivated.`);
  };

  if (state.loading) return <Spinner label="Loading accounts" />;

  return (
    <section className="space-y-6">
      <PageHeader title="User accounts" description="Approve access requests, assign roles and deactivate accounts." />
      <Alert tone={message.tone}>{message.text}</Alert>
      <Alert tone="error">{state.error}</Alert>

      <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              {['Username', 'Name', 'Email', 'Status', 'Roles', 'Actions'].map((heading) => (
                <th key={heading} scope="col" className="px-4 py-3 text-left text-xs font-semibold uppercase tracking-wide text-stone-500">
                  {heading}
                </th>
              ))}
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {state.users.map((target) => {
              const isMe = target.username === me.username;
              const pending = !target.active || target.roles.length === 0;
              return (
                <tr key={target.id}>
                  <td className="px-4 py-3 font-medium text-stone-900">{target.username}{isMe && <span className="ml-2 text-xs text-stone-500">(you)</span>}</td>
                  <td className="px-4 py-3">{target.fullName}</td>
                  <td className="px-4 py-3 text-stone-600">{target.email}</td>
                  <td className="px-4 py-3"><StatusBadge status={target.active ? 'ACTIVE' : 'PENDING_APPROVAL'} /></td>
                  <td className="px-4 py-3 text-stone-700">{target.roles.map((r) => ROLE_LABELS[r] ?? r).join(', ') || '—'}</td>
                  <td className="px-4 py-3">
                    {isMe ? (
                      <span className="text-xs text-stone-500">Your account</span>
                    ) : (
                      <div className="flex flex-wrap items-center gap-2">
                        {pending && (
                          <>
                            <select
                              aria-label={`Role for ${target.username}`}
                              value={roleChoice[target.id] ?? ALL_ROLES[0]}
                              onChange={(event) => setRoleChoice((current) => ({ ...current, [target.id]: event.target.value }))}
                              className="rounded-md border border-stone-300 px-2 py-1 text-xs"
                            >
                              {ALL_ROLES.map((role) => (
                                <option key={role} value={role}>{ROLE_LABELS[role]}</option>
                              ))}
                            </select>
                            <button type="button" disabled={busyId !== null} onClick={() => approve(target)} className="rounded-md border border-emerald-300 px-3 py-1 text-xs font-medium text-emerald-800 hover:bg-emerald-50 disabled:opacity-50">
                              Approve
                            </button>
                          </>
                        )}
                        {!pending && target.active && (
                          <button type="button" disabled={busyId !== null} onClick={() => deactivate(target)} className="rounded-md border border-rose-300 px-3 py-1 text-xs font-medium text-rose-700 hover:bg-rose-50 disabled:opacity-50">
                            Deactivate
                          </button>
                        )}
                      </div>
                    )}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </section>
  );
}
