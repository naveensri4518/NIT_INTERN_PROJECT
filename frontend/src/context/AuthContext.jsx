import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { authService } from '../services/authService';
import { setUnauthorizedHandler } from '../services/apiClient';
import { hasAnyRole } from '../config/roles';

const AuthContext = createContext(null);

const EXPIRED_MESSAGE = 'Your session has expired. Please sign in again.';

/**
 * Holds the signed-in user's profile in memory only. The session itself is an HttpOnly cookie that scripts cannot
 * read. Nothing is written to localStorage or sessionStorage, so the session cannot be copied by script and does not
 * survive a closed browser.
 */
export function AuthProvider({ children }) {
  // status: 'loading' while the initial session check runs, then 'authenticated' or 'anonymous'.
  const [state, setState] = useState({ status: 'loading', user: null });
  const [notice, setNotice] = useState('');

  // A protected request returned 401: the session has ended on the server.
  const expire = useCallback(() => {
    setState({ status: 'anonymous', user: null });
    setNotice(EXPIRED_MESSAGE);
  }, []);

  useEffect(() => {
    setUnauthorizedHandler(expire);
    return () => setUnauthorizedHandler(null);
  }, [expire]);

  useEffect(() => {
    let active = true;
    authService.currentUser()
      .then((user) => {
        if (active) setState({ status: 'authenticated', user });
      })
      .catch(() => {
        if (active) setState({ status: 'anonymous', user: null });
      });
    return () => {
      active = false;
    };
  }, []);

  const login = useCallback(async (credentials) => {
    const user = await authService.login(credentials);
    setNotice('');
    setState({ status: 'authenticated', user });
    return user;
  }, []);

  const logout = useCallback(async () => {
    try {
      await authService.logout();
    } catch {
      // The session may already have expired. Clearing local state is enough.
    }
    setState({ status: 'anonymous', user: null });
  }, []);

  const value = useMemo(() => ({
    status: state.status,
    user: state.user,
    notice,
    clearNotice: () => setNotice(''),
    login,
    logout,
    hasAnyRole: (allowed) => hasAnyRole(state.user?.roles ?? [], allowed),
  }), [state, notice, login, logout]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return context;
}
