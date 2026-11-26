import { Link } from 'react-router-dom';

export default function ForbiddenPage() {
  return (
    <div className="flex min-h-screen items-center justify-center px-4">
      <div className="max-w-md text-center">
        <h1 className="text-2xl font-semibold text-stone-900">Access not permitted</h1>
        <p className="mt-2 text-sm text-stone-600">
          Your role does not include this page. If you need it, ask an administrator.
        </p>
        <Link to="/dashboard" className="mt-4 inline-block text-sm font-medium text-orange-700 hover:underline">
          Back to your dashboard
        </Link>
      </div>
    </div>
  );
}
