import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ok, signInAs } from '../testing';
import { ReportsPage } from './reports/reports';
import { UsersPage } from './users/users';
import { VerificationsPage } from './verifications/verifications';

describe('moderation pages', () => {
  let http: HttpTestingController;

  function setup(role: 'MODERATOR' | 'SUPPORT') {
    signInAs(role);
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    // Images are fetched as blobs; answer them with an empty image.
    globalThis.URL.createObjectURL ??= () => 'blob:test';
    globalThis.URL.revokeObjectURL ??= () => undefined;
  }

  afterEach(() => sessionStorage.clear());

  it('lists users found by the search', async () => {
    setup('SUPPORT');
    const fixture = TestBed.createComponent(UsersPage);
    fixture.detectChanges();

    http.expectOne((r) => r.url === '/api/v1/admin/users').flush(
      ok({
        items: [
          { id: 'u1', displayName: 'Ravi', email: 'ravi@example.com', status: 'SUSPENDED', verified: true,
            createdAt: '2026-11-01T00:00:00Z', reportCount: 2 },
        ],
        total: 1,
      }),
    );
    await fixture.whenStable();
    fixture.detectChanges();

    const row = (fixture.nativeElement as HTMLElement).querySelector('tbody tr')!;
    expect(row.textContent).toContain('Ravi');
    expect(row.textContent).toContain('Suspended');
    expect(row.textContent).toContain('Verified');
  });

  it('requires a reason before a selfie can be rejected', async () => {
    setup('MODERATOR');
    const fixture = TestBed.createComponent(VerificationsPage);
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/admin/verifications').flush(
      ok({ items: [{ requestId: 'v1', userId: 'u1', status: 'PENDING', submittedAt: '2026-11-22T10:00:00Z' }], total: 1 }),
    );
    await fixture.whenStable();
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    (el.querySelector('tbody .link-button') as HTMLButtonElement).click();
    fixture.detectChanges();
    http.match(() => true).forEach((r) => r.flush(r.request.responseType === 'blob' ? new Blob() : ok({ photos: [] })));
    await fixture.whenStable();
    fixture.detectChanges();

    const reject = Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Reject')!;
    expect(reject.disabled).toBe(true);
    expect(el.textContent).toContain('This is not liveness detection.');
  });

  it('support staff can read reports but not act on them', async () => {
    setup('SUPPORT');
    const fixture = TestBed.createComponent(ReportsPage);
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/admin/reports').flush(
      ok({
        items: [
          { id: 'r1', reportedUserId: 'u2', reportedName: 'Sam', reason: 'HARASSMENT', status: 'OPEN',
            evidenceJson: '{"message":{"body":"rude"}}', createdAt: '2026-11-22T10:00:00Z' },
        ],
        total: 1,
      }),
    );
    await fixture.whenStable();
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    (el.querySelector('tbody .link-button') as HTMLButtonElement).click();
    fixture.detectChanges();

    const detail = el.querySelector('[data-testid="report-detail"]')!;
    expect(detail.textContent).toContain('rude');
    expect(detail.textContent).not.toContain('Mark resolved');
  });
});
