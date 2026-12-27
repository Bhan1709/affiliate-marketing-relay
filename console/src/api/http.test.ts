import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  ApiError,
  apiRequest,
  errorMessage,
  setUnauthorizedHandler,
  withQuery
} from './http';
import { jsonResponse, stubFetch } from '../test/helpers';

afterEach(() => {
  vi.unstubAllGlobals();
  setUnauthorizedHandler(null);
});

describe('withQuery', () => {
  it('adds non-empty values and skips blanks, nulls and undefined', () => {
    expect(
      withQuery('/api/v1/conversions', {
        program: 'acme',
        status: 'ATTRIBUTED',
        page: 2,
        q: '   ',
        from: undefined,
        to: null
      })
    ).toBe('/api/v1/conversions?program=acme&status=ATTRIBUTED&page=2');
  });

  it('returns the bare path when nothing is set', () => {
    expect(withQuery('/api/v1/programs', {})).toBe('/api/v1/programs');
  });

  it('encodes query values', () => {
    expect(withQuery('/api/v1/conversions', { q: 'ORD 1042 & more' })).toBe(
      '/api/v1/conversions?q=ORD+1042+%26+more'
    );
  });
});

describe('apiRequest', () => {
  it('sends JSON, bearer token and parses the response', async () => {
    const calls = stubFetch(() => jsonResponse({ ok: true }));

    const body = await apiRequest<{ ok: boolean }>('/api/v1/example', {
      method: 'POST',
      body: { hello: 'world' },
      token: 'secret'
    });

    expect(body).toEqual({ ok: true });
    expect(calls).toHaveLength(1);
    expect(calls[0].url).toBe('/api/v1/example');
    expect(calls[0].method).toBe('POST');
    expect(calls[0].headers.Authorization).toBe('Bearer secret');
    expect(calls[0].headers['Content-Type']).toBe('application/json');
    expect(calls[0].body).toEqual({ hello: 'world' });
  });

  it('turns problem+json into an ApiError carrying field errors', async () => {
    stubFetch(() =>
      jsonResponse(
        {
          title: 'Invalid request',
          detail: 'One or more fields are invalid',
          errors: [{ field: 'amount', message: 'must be greater than or equal to 0' }]
        },
        400
      )
    );

    const error = (await apiRequest('/api/v1/simulations/attribution', {
      method: 'POST',
      body: {}
    }).catch((failure: unknown) => failure)) as ApiError;

    expect(error).toBeInstanceOf(ApiError);
    expect(error.status).toBe(400);
    expect(error.message).toBe('One or more fields are invalid');
    expect(error.problem.errors).toEqual([
      { field: 'amount', message: 'must be greater than or equal to 0' }
    ]);
    expect(errorMessage(error)).toContain('amount must be greater than or equal to 0');
  });

  it('calls the unauthorized handler only when a token was sent', async () => {
    const handler = vi.fn();
    setUnauthorizedHandler(handler);
    stubFetch(() => jsonResponse({ title: 'Unauthorized' }, 401));

    await expect(apiRequest('/api/v1/auth/login', { method: 'POST', body: {} })).rejects.toBeInstanceOf(
      ApiError
    );
    expect(handler).not.toHaveBeenCalled();

    await expect(apiRequest('/api/v1/programs', { token: 'stale' })).rejects.toMatchObject({
      status: 401
    });
    expect(handler).toHaveBeenCalledTimes(1);
  });

  it('reports an unreachable backend in plain words', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new TypeError('Failed to fetch');
      })
    );

    await expect(apiRequest('/api/v1/programs')).rejects.toMatchObject({
      status: 0,
      message: 'Is the backend running on port 8080?'
    });
  });

  it('returns undefined for 204 responses', async () => {
    const calls = stubFetch(() => jsonResponse(null, 204));

    await expect(
      apiRequest('/api/v1/auth/logout', { method: 'POST', token: 'secret' })
    ).resolves.toBeUndefined();
    expect(calls).toHaveLength(1);
  });
});

describe('errorMessage', () => {
  it('falls back for unknown failures', () => {
    expect(errorMessage(null)).toBe('Something went wrong.');
    expect(errorMessage(new Error('Boom'))).toBe('Boom');
  });
});
