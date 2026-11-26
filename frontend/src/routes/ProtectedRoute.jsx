import { Navigate, useLocation } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import Spinner from '../components/ui/Spinner';

/**
 * Guards a route. Anonymous visitors go to /login and come back afterwards. Signed-in users without one of the
 * allowed roles go to /forbidden. This is a UI convenience only: every API call is checked again by the backend.
 */
export default function ProtectedRoute({ roles = [], children }) {
  const { status, hasAnyRole } = useAuth();
  const location = useLocation();

  if (status === 'loading') {
    return (
      <div className="flex min-h-[50vh] items-center justify-center">
        <Spinner label="Checking your session" />
      </div>
    );
  }

  if (status !== 'authenticated') {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  }

  if (!hasAnyRole(roles)) {
    return <Navigate to="/forbidden" replace />;
  }

  return children;
}
