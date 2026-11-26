import { Link } from 'react-router-dom';

export default function NotFoundPage() {
  return (
    <div className="flex min-h-screen items-center justify-center px-4">
      <div className="text-center">
        <h1 className="text-2xl font-semibold text-stone-900">Page not found</h1>
        <Link to="/dashboard" className="mt-4 inline-block text-sm font-medium text-orange-700 hover:underline">
          Go to the dashboard
        </Link>
      </div>
    </div>
  );
}
