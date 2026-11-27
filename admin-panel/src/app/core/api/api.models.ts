/** Mirrors the backend's standard response envelope (com.datingapp.common.api.ApiResponse). */
export interface ApiResponse<T> {
  success: boolean;
  data?: T;
  error?: ApiErrorBody;
  timestamp: string;
}

export interface FieldError {
  field: string;
  message: string;
}

export interface ApiErrorBody {
  code: string;
  message: string;
  fieldErrors?: FieldError[];
  requestId?: string;
}

/** Normalised error used throughout the admin panel; `message` is safe to display. */
export class ApiError extends Error {
  constructor(
    message: string,
    readonly code: string,
    readonly status: number,
    readonly requestId?: string,
    readonly fieldErrors: FieldError[] = [],
  ) {
    super(message);
    this.name = 'ApiError';
  }

  /** The message plus any field-level details, for showing under a form. */
  get details(): string {
    return this.fieldErrors.length ? `${this.message} ${this.fieldErrors.map((f) => f.message).join(' ')}` : this.message;
  }
}

export interface Page<T> {
  items: T[];
  total: number;
}
