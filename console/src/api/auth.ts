import { apiRequest, ApiError } from './http';

export interface LoginResponse {
  token: string;
  user?: {
    email: string;
    role?: string;
  };
}

/**
 * Milestone 2: the backend identity module (POST /api/v1/auth/login) is not built yet.
 * Vite's dev server therefore uses a stand-in login. Once the real endpoint exists,
 * start the console with VITE_AUTH_MODE=real (or run a production build).
 */
export function usesMockAuth(): boolean {
  return import.meta.env.DEV && import.meta.env.VITE_AUTH_MODE !== 'real';
}

export async function loginRequest(email: string, password: string): Promise<LoginResponse> {
  if (usesMockAuth()) {
    if (!email.includes('@') || password.length < 8) {
      throw new ApiError(400, {
        title: 'Invalid request',
        detail: 'Enter an email address and a password of at least 8 characters.'
      });
    }
    const randomPart = typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID()
      : `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`;
    return {
      token: `mock.${randomPart}`,
      user: { email }
    };
  }

  return apiRequest<LoginResponse>('/api/v1/auth/login', {
    method: 'POST',
    body: { email, password }
  });
}