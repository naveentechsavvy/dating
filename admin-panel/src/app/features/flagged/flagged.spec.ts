import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ok } from '../../testing';
import { FlaggedPage } from './flagged';

describe('FlaggedPage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [FlaggedPage],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lists flagged accounts with their reasons and a link to review them', async () => {
    const fixture = TestBed.createComponent(FlaggedPage);
    fixture.detectChanges();
    http.expectOne('/api/v1/admin/flagged').flush(
      ok([
        {
          id: 'u1',
          email: 'ravi@example.com',
          displayName: 'Ravi',
          status: 'ACTIVE',
          reasons: [
            'Reported by 3 people in 30 days',
            'Sent the same message to 6 matches in 24 hours',
          ],
        },
      ]),
    );
    await fixture.whenStable();
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;

    const table = el.querySelector('[data-testid="flagged"]')!;
    expect(table.textContent).toContain('Ravi');
    expect(table.textContent).toContain('Reported by 3 people in 30 days');
    expect(table.querySelectorAll('.reasons li')).toHaveLength(2);
    expect(table.querySelector('a')?.getAttribute('href')).toBe('/users/u1');
  });

  it('says when nothing is flagged', async () => {
    const fixture = TestBed.createComponent(FlaggedPage);
    fixture.detectChanges();
    http.expectOne('/api/v1/admin/flagged').flush(ok([]));
    await fixture.whenStable();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'No flagged accounts. All clear.',
    );
  });
});
