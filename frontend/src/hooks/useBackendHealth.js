import { useEffect, useState } from 'react';
import { fetchBackendHealth } from '../services/healthService';

/**
 * Loads backend health once on mount.
 * Returns { status: 'loading' | 'success' | 'error', data, error }.
 */
export function useBackendHealth() {
  const [state, setState] = useState({ status: 'loading', data: null, error: null });

  useEffect(() => {
    let cancelled = false;

    fetchBackendHealth()
      .then((data) => {
        if (!cancelled) setState({ status: 'success', data, error: null });
      })
      .catch((error) => {
        if (!cancelled) setState({ status: 'error', data: null, error: error.message });
      });

    return () => {
      cancelled = true;
    };
  }, []);

  return state;
}
