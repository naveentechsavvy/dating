import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ok } from '../../testing';
import { PlansPage } from './plans';

describe('PlansPage', () => {
  let http: HttpTestingController;

  const plan = {
    id: 'p1',
    code: 'PREMIUM_1M',
    name: 'Premium · 1 month',
    description: 'Unlimited likes',
    priceMinor: 10000,
    currency: 'INR',
    durationDays: 30,
    sortOrder: 1,
    active: true,
    entitlements: { unlimitedLikes: true, seeWhoLikesYou: true, undo: true, boost: false },
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [PlansPage],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('shows and edits prices in rupees, and saves them in paise', async () => {
    const fixture = TestBed.createComponent(PlansPage);
    fixture.detectChanges();
    http.expectOne('/api/v1/admin/plans').flush(ok([plan]));
    await fixture.whenStable();
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;

    (el.querySelector('.link-button') as HTMLButtonElement).click();
    fixture.detectChanges();
    const priceInput = el.querySelector('input[formcontrolname="price"]') as HTMLInputElement;
    expect(priceInput.value).toBe('100');

    priceInput.value = '260';
    priceInput.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    (el.querySelector('button[type="submit"]') as HTMLButtonElement).click();

    const save = http.expectOne('/api/v1/admin/plans/p1');
    expect(save.request.method).toBe('PUT');
    expect(save.request.body.priceMinor).toBe(26000);
    // Entitlements, including Undo and Boost, round-trip unchanged.
    expect(save.request.body.entitlements).toEqual({
      unlimitedLikes: true,
      seeWhoLikesYou: true,
      undo: true,
      boost: false,
    });
    save.flush(ok({ ...plan, priceMinor: 26000 }));
    http.expectOne('/api/v1/admin/plans').flush(ok([{ ...plan, priceMinor: 26000 }]));
  });
});
