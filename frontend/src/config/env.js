/**
 * Frontend configuration. Only VITE_-prefixed variables reach the browser, and none of them may hold secrets.
 */
export const appConfig = {
  appName: 'NEXORA ERP',
  tagline: 'Manufacturing & Audit Intelligence System',
  // Relative by default, so in development the Vite proxy forwards /api to the backend on the same origin.
  apiBaseUrl: import.meta.env.VITE_API_BASE_URL || '/api',
};
