import { HttpTestingController } from '@angular/common/http/testing';

/** A successful API envelope. */
export function ok<T>(data: T) {
  return { success: true, data, timestamp: '2026-11-23T00:00:00Z' };
}

/** A failed API envelope with its HTTP status. */
export function fail(http: HttpTestingController, url: string, status: number, code: string, message: string): void {
  http
    .expectOne((r) => r.url === url)
    .flush({ success: false, error: { code, message }, timestamp: '2026-11-23T00:00:00Z' }, { status, statusText: code });
}

/** Stores a signed-in session the way AuthService does, before the service is created. */
export function signInAs(role: 'SUPER_ADMIN' | 'MODERATOR' | 'SUPPORT'): void {
  sessionStorage.setItem(
    'admin.session',
    JSON.stringify({
      token: 'test-token',
      expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
      admin: { id: 'a1', email: 'mod@test.local', displayName: 'Test Admin', role, status: 'ACTIVE', createdAt: '' },
    }),
  );
}
