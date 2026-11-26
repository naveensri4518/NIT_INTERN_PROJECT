import axios from 'axios';
import { appConfig } from '../config/env';
import { toApiError } from './apiError';

/**
 * The only HTTP client in the app.
 *
 * Authentication uses the HttpOnly session cookie set by the backend. JavaScript never sees the token, and the
 * browser attaches it to same-origin requests. The X-Requested-With header marks each request as deliberate, which
 * the backend requires for state-changing requests that carry the cookie.
 */
const apiClient = axios.create({
  baseURL: appConfig.apiBaseUrl,
  timeout: 15000,
  withCredentials: true,
  headers: {
    Accept: 'application/json',
    'X-Requested-With': 'XMLHttpRequest',
  },
});

// Endpoints where a 401 means "wrong credentials" or "not signed in", not "session expired".
const SESSION_ENDPOINTS = ['/auth/login', '/auth/register', '/auth/me'];

let unauthorizedHandler = null;

/** Registered by AuthProvider. Called when a protected request returns 401, which means the session has ended. */
export function setUnauthorizedHandler(handler) {
  unauthorizedHandler = handler;
}

apiClient.interceptors.response.use(
  (response) => response,
  (error) => {
    const apiError = toApiError(error);
    const url = error.config?.url ?? '';
    const isSessionEndpoint = SESSION_ENDPOINTS.some((path) => url.endsWith(path));
    if (apiError.status === 401 && !isSessionEndpoint && unauthorizedHandler) {
      unauthorizedHandler();
    }
    return Promise.reject(apiError);
  },
);

export default apiClient;
