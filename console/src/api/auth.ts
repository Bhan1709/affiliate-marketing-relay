import { apiRequest } from './http';
import type { LoginResponse, StreamTokenResponse, User } from './types';

export async function loginRequest(email: string, password: string): Promise<LoginResponse> {
  return apiRequest<LoginResponse>('/api/v1/auth/login', {
    method: 'POST',
    body: { email, password }
  });
}

/** Best-effort: revokes the token on the server. The caller clears local state regardless. */
export async function logoutRequest(token: string): Promise<void> {
  await apiRequest<void>('/api/v1/auth/logout', { method: 'POST', token });
}

export async function meRequest(token: string): Promise<User> {
  return apiRequest<User>('/api/v1/auth/me', { token });
}

export async function streamTokenRequest(token: string): Promise<StreamTokenResponse> {
  return apiRequest<StreamTokenResponse>('/api/v1/auth/stream-token', {
    method: 'POST',
    token
  });
}
