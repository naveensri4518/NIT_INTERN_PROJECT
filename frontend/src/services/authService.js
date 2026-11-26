import apiClient from './apiClient';

/** Session calls. Tokens are never read or stored here. The server sets and clears the session cookie. */
export const authService = {
  async login({ username, password }) {
    const { data } = await apiClient.post('/auth/login', { username, password });
    return data.user;
  },

  async currentUser() {
    const { data } = await apiClient.get('/auth/me');
    return data;
  },

  async logout() {
    await apiClient.post('/auth/logout');
  },

  async register(payload) {
    const { data } = await apiClient.post('/auth/register', payload);
    return data;
  },

  async changePassword(payload) {
    await apiClient.post('/auth/change-password', payload);
  },
};
