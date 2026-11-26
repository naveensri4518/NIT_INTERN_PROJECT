import { useState } from 'react';
import { Link } from 'react-router-dom';
import Alert from '../../components/ui/Alert';
import { authService } from '../../services/authService';
import { toApiError } from '../../services/apiError';

// Mirrors the backend password policy (AuthDtos.PASSWORD_REGEX). The server checks it again.
const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d).{10,200}$/;
const USERNAME_PATTERN = /^[a-z0-9._-]{3,50}$/;

/**
 * Public access request. The account is created inactive and without a role. An administrator approves it and
 * assigns the role. The form has no role field, and the server ignores any role a caller sends.
 */
export default function RegisterPage() {
  const [form, setForm] = useState({ username: '', email: '', fullName: '', password: '', confirm: '' });
  const [fieldErrors, setFieldErrors] = useState({});
  const [formError, setFormError] = useState('');
  const [successMessage, setSuccessMessage] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const update = (field) => (event) => {
    setForm((current) => ({ ...current, [field]: event.target.value }));
    setFieldErrors((current) => ({ ...current, [field]: undefined }));
  };

  const validate = () => {
    const errors = {};
    const username = form.username.trim().toLowerCase();
    if (!USERNAME_PATTERN.test(username)) errors.username = 'Use 3 to 50 lowercase letters, digits, dot, underscore or hyphen.';
    if (!/^\S+@\S+\.\S+$/.test(form.email.trim())) errors.email = 'Enter a valid email address.';
    if (!form.fullName.trim()) errors.fullName = 'Enter your full name.';
    if (!PASSWORD_PATTERN.test(form.password)) errors.password = 'Use 10 or more characters with a letter and a digit.';
    if (form.confirm !== form.password) errors.confirm = 'The passwords do not match.';
    return errors;
  };

  const handleSubmit = async (event) => {
    event.preventDefault();
    const errors = validate();
    setFieldErrors(errors);
    setFormError('');
    setSuccessMessage('');
    if (Object.keys(errors).length > 0) return;

    setSubmitting(true);
    try {
      const response = await authService.register({
        username: form.username.trim().toLowerCase(),
        email: form.email.trim(),
        fullName: form.fullName.trim(),
        password: form.password,
      });
      setSuccessMessage(response.message);
      setForm({ username: '', email: '', fullName: '', password: '', confirm: '' });
    } catch (error) {
      const apiError = toApiError(error);
      setFormError(apiError.message);
      setFieldErrors(apiError.fieldErrors);
    } finally {
      setSubmitting(false);
    }
  };

  const field = (id, label, type = 'text', autoComplete) => (
    <div>
      <label htmlFor={id} className="mb-1 block text-sm font-medium text-stone-700">{label}</label>
      <input
        id={id}
        type={type}
        autoComplete={autoComplete}
        value={form[id]}
        onChange={update(id)}
        aria-invalid={Boolean(fieldErrors[id])}
        className="w-full rounded-lg border border-stone-300 px-3 py-2 text-sm focus:border-orange-500 focus:outline-none focus:ring-2 focus:ring-orange-500/30"
      />
      {fieldErrors[id] && <p className="mt-1 text-xs text-rose-700">{fieldErrors[id]}</p>}
    </div>
  );

  return (
    <div className="flex min-h-screen items-center justify-center bg-stone-50 px-4 py-12">
      <div className="w-full max-w-md">
        <h1 className="text-2xl font-semibold text-stone-900">Request access</h1>
        <p className="mt-1 text-sm text-stone-600">
          Your account is reviewed by an administrator, who assigns your role before you can sign in.
        </p>

        <div className="mt-6 rounded-xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="space-y-4">
            <Alert tone="success">{successMessage}</Alert>
            <Alert tone="error">{formError}</Alert>
          </div>

          <form className="mt-4 space-y-4" onSubmit={handleSubmit} noValidate>
            {field('username', 'Username', 'text', 'username')}
            {field('email', 'Email', 'email', 'email')}
            {field('fullName', 'Full name', 'text', 'name')}
            {field('password', 'Password', 'password', 'new-password')}
            {field('confirm', 'Confirm password', 'password', 'new-password')}
            <button
              type="submit"
              disabled={submitting}
              className="w-full rounded-lg bg-orange-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-orange-700 disabled:opacity-60"
            >
              {submitting ? 'Submitting...' : 'Submit request'}
            </button>
          </form>
        </div>

        <p className="mt-6 text-center text-sm text-stone-600">
          Already approved?{' '}
          <Link to="/login" className="font-medium text-orange-700 hover:underline">Sign in</Link>
        </p>
      </div>
    </div>
  );
}
