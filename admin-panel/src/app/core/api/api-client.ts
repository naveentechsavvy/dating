import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, InjectionToken, inject } from '@angular/core';
import { Observable, catchError, map, throwError } from 'rxjs';
import { ApiError, ApiResponse } from './api.models';

/**
 * Base path of the versioned API. In development the Angular dev server proxies /api to the
 * backend (see proxy.conf.json), so the panel and API share an origin and no CORS is involved.
 */
export const API_BASE_URL = new InjectionToken<string>('API_BASE_URL', {
  providedIn: 'root',
  factory: () => '/api/v1',
});

export type QueryParams = Record<string, string | number | boolean | null | undefined>;

/** Unwraps the `{ success, data, error }` envelope and converts every failure into {@link ApiError}. */
@Injectable({ providedIn: 'root' })
export class ApiClient {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(API_BASE_URL);

  get<T>(path: string, query?: QueryParams): Observable<T> {
    return this.http
      .get<ApiResponse<T>>(this.url(path), { params: toParams(query) })
      .pipe(map(unwrap<T>), catchError(rethrow));
  }

  post<T>(path: string, body: unknown = {}): Observable<T> {
    return this.http.post<ApiResponse<T>>(this.url(path), body).pipe(map(unwrap<T>), catchError(rethrow));
  }

  put<T>(path: string, body: unknown): Observable<T> {
    return this.http.put<ApiResponse<T>>(this.url(path), body).pipe(map(unwrap<T>), catchError(rethrow));
  }

  /** Binary content (photos, selfies), fetched with the admin token like any other request. */
  getBlob(path: string): Observable<Blob> {
    return this.http.get(this.url(path), { responseType: 'blob' }).pipe(catchError(rethrow));
  }

  private url(path: string): string {
    return `${this.baseUrl}${path}`;
  }
}

function toParams(query?: QueryParams): HttpParams {
  let params = new HttpParams();
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value !== null && value !== undefined && value !== '') {
      params = params.set(key, String(value));
    }
  }
  return params;
}

function unwrap<T>(body: ApiResponse<T> | null): T {
  if (body?.success) {
    return body.data as T;
  }
  throw new ApiError('Received an unexpected response from the server.', 'UNEXPECTED', 0);
}

function rethrow(err: unknown): Observable<never> {
  return throwError(() => toApiError(err));
}

export function toApiError(err: unknown): ApiError {
  if (err instanceof ApiError) {
    return err;
  }
  if (err instanceof HttpErrorResponse) {
    const envelope = err.error as Partial<ApiResponse<unknown>> | null;
    if (envelope?.error?.code) {
      return new ApiError(
        envelope.error.message,
        envelope.error.code,
        err.status,
        envelope.error.requestId,
        envelope.error.fieldErrors,
      );
    }
    if (err.status === 0) {
      return new ApiError("Can't reach the server. Check that the backend is running.", 'NETWORK_UNAVAILABLE', 0);
    }
    // e.g. the dev proxy answering 502/504 when the backend is down.
    if (err.status >= 500) {
      return new ApiError('The server is unavailable. Please try again shortly.', 'SERVER_UNAVAILABLE', err.status);
    }
    return new ApiError('Something went wrong. Please try again.', 'UNEXPECTED', err.status);
  }
  return new ApiError('Something went wrong. Please try again.', 'UNEXPECTED', 0);
}
