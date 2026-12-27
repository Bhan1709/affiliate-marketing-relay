export interface ProblemDetail {
  title?: string;
  status?: number;
  detail?: string;
  errors?: { field: string; message: string }[];
}

export class ApiError extends Error {
  readonly status: number;
  readonly problem: ProblemDetail;

  constructor(status: number, problem: ProblemDetail) {
    super(problem.detail || problem.title || `Request failed with status ${status}`);
    this.name = 'ApiError';
    this.status = status;
    this.problem = problem;
  }
}

type QueryValue = string | number | boolean | null | undefined;

/** Builds `/path?a=1&b=2`, leaving out empty values so URLs stay tidy. */
export function withQuery(path: string, params: Record<string, QueryValue>): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value === null || value === undefined) continue;
    const text = String(value).trim();
    if (text === '') continue;
    search.set(key, text);
  }
  const query = search.toString();
  return query ? `${path}?${query}` : path;
}

let unauthorizedHandler: (() => void) | null = null;

/**
 * Called when a request that carried a login token comes back 401. The shell
 * registers this to clear the session and send the operator back to login.
 */
export function setUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler;
}

interface RequestOptions {
  method?: string;
  body?: unknown;
  token?: string | null;
}

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' };
  if (options.body !== undefined) headers['Content-Type'] = 'application/json';
  if (options.token) headers.Authorization = `Bearer ${options.token}`;

  let response: Response;
  try {
    response = await fetch(path, {
      method: options.method ?? 'GET',
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body)
    });
  } catch {
    throw new ApiError(0, {
      title: 'Cannot reach Relay',
      detail: 'Is the backend running on port 8080?'
    });
  }

  if (!response.ok) {
    let problem: ProblemDetail = {};
    try {
      problem = (await response.json()) as ProblemDetail;
    } catch {
      // The response was not problem+json; fall back to the status code message.
    }
    if (response.status === 401 && options.token) {
      unauthorizedHandler?.();
    }
    throw new ApiError(response.status, problem);
  }

  if (response.status === 204) return undefined as T;
  return (await response.json()) as T;
}

/** Turns any thrown value into a sentence suitable for an alert box. */
export function errorMessage(error: unknown, fallback = 'Something went wrong.'): string {
  if (error instanceof ApiError) {
    const fields = error.problem.errors ?? [];
    if (fields.length > 0) {
      return `${error.message}: ${fields.map((entry) => `${entry.field} ${entry.message}`).join(', ')}`;
    }
    return error.message;
  }
  return error instanceof Error && error.message ? error.message : fallback;
}
