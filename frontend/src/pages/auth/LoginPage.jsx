import { useState } from 'react';
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import Alert from '../../components/ui/Alert';
import { appConfig } from '../../config/env';
import { toApiError } from '../../services/apiError';

export default function LoginPage() {
  const { status, login, notice, clearNotice } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const destination = location.state?.from ?? '/dashboard';

  const [form, setForm] = useState({ username: '', password: '' });
  const [fieldErrors, setFieldErrors] = useState({});
  const [formError, setFormError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  if (status === 'authenticated') {
    return <Navigate to={destination} replace />;
  }

  const update = (field) => (event) => {
    setForm((current) => ({ ...current, [field]: event.target.value }));
    setFieldErrors((current) => ({ ...current, [field]: undefined }));
  };

  const handleSubmit = async (event) => {
    event.preventDefault();
    const errors = {};
    if (!form.username.trim()) errors.username = 'Enter your username.';
    if (!form.password) errors.password = 'Enter your password.';
    setFieldErrors(errors);
    setFormError('');
    if (Object.keys(errors).length > 0) return;

    setSubmitting(true);
    clearNotice();
    try {
      await login({ username: form.username.trim(), password: form.password });
      navigate(destination, { replace: true });
    } catch (error) {
      const apiError = toApiError(error);
      setFormError(apiError.message);
      setFieldErrors(apiError.fieldErrors);
      setForm((current) => ({ ...current, password: '' }));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-stone-50 px-4 py-12">
      <div className="w-full max-w-md">
        <div className="mb-8 text-center">
          <div className="mx-auto mb-4 flex h-12 w-12 items-center justify-center rounded-xl bg-orange-600 text-lg font-bold text-white">
            N
          </div>
          <h1 className="text-2xl font-semibold text-stone-900">Sign in to {appConfig.appName}</h1>
          <p className="mt-1 text-sm text-stone-600">{appConfig.tagline}</p>
        </div>

        <div className="rounded-xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="space-y-4">
            <Alert tone="info">{notice}</Alert>
            <Alert tone="error">{formError}</Alert>
          </div>

          <form className="mt-4 space-y-4" onSubmit={handleSubmit} noValidate>
            <div>
              <label htmlFor="username" className="mb-1 block text-sm font-medium text-stone-700">Username</label>
              <input
                id="username"
                name="username"
                autoComplete="username"
                autoFocus
                value={form.username}
                onChange={update('username')}
                aria-invalid={Boolean(fieldErrors.username)}
                className="w-full rounded-lg border border-stone-300 px-3 py-2 text-sm focus:border-orange-500 focus:outline-none focus:ring-2 focus:ring-orange-500/30"
              />
              {fieldErrors.username && <p className="mt-1 text-xs text-rose-700">{fieldErrors.username}</p>}
            </div>

            <div>
              <label htmlFor="password" className="mb-1 block text-sm font-medium text-stone-700">Password</label>
              <input
                id="password"
                name="password"
                type="password"
                autoComplete="current-password"
                value={form.password}
                onChange={update('password')}
                aria-invalid={Boolean(fieldErrors.password)}
                className="w-full rounded-lg border border-stone-300 px-3 py-2 text-sm focus:border-orange-500 focus:outline-none focus:ring-2 focus:ring-orange-500/30"
              />
              {fieldErrors.password && <p className="mt-1 text-xs text-rose-700">{fieldErrors.password}</p>}
            </div>

            <button
              type="submit"
              disabled={submitting}
              className="w-full rounded-lg bg-orange-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-orange-700 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {submitting ? 'Signing in...' : 'Sign in'}
            </button>
          </form>
        </div>

        <p className="mt-6 text-center text-sm text-stone-600">
          Need an account?{' '}
          <Link to="/register" className="font-medium text-orange-700 hover:underline">
            Request access
          </Link>
        </p>
      </div>
    </div>
  );
}
