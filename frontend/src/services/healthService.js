import apiClient from './apiClient';

/**
 * Calls GET /api/health on the backend. Used to confirm the frontend can reach the API.
 */
export async function fetchBackendHealth() {
  const { data } = await apiClient.get('/health');
  return data;
}
