export interface Problem {
  code?: string;
  detail?: string;
  requestId?: string;
  errors?: { field: string | null; message: string }[];
}

/** Every failed request becomes one of these. Status 0 means that no answer arrived at all. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly retryAfterSeconds: number | null;
  readonly fieldErrors: { field: string | null; message: string }[];

  constructor(status: number, problem: Problem = {}, retryAfterSeconds: number | null = null) {
    super(problem.detail ?? (status === 0 ? 'The server could not be reached. Check your connection.' : 'The request failed.'));
    this.status = status;
    this.code = problem.code ?? (status === 0 ? 'UNREACHABLE' : 'UNKNOWN');
    this.retryAfterSeconds = retryAfterSeconds;
    this.fieldErrors = problem.errors ?? [];
  }

  /**
   * True if the server may or may not have done the work. Only a request that carries an idempotency key may be
   * repeated after this.
   */
  get outcomeUnknown(): boolean {
    return this.status === 0 || this.status >= 500;
  }
}
