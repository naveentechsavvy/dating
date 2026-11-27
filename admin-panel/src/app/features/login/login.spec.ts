import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { authInterceptor } from '../../core/auth/auth.interceptor';
import { AuthService } from '../../core/auth/auth.service';
import { fail, ok } from '../../testing';
import { LoginPage } from './login';

describe('LoginPage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [LoginPage],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    sessionStorage.clear();
  });

  function fill(el: HTMLElement, email: string, password: string): void {
    const [emailInput, passwordInput] = Array.from(el.querySelectorAll('input'));
    emailInput.value = email;
    emailInput.dispatchEvent(new Event('input'));
    passwordInput.value = password;
    passwordInput.dispatchEvent(new Event('input'));
  }

  it('shows the server message when sign-in fails', async () => {
    const fixture = TestBed.createComponent(LoginPage);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    fill(el, 'mod@test.local', 'wrong-pass-1');
    fixture.detectChanges();
    (el.querySelector('button[type="submit"]') as HTMLButtonElement).click();

    fail(http, '/api/v1/admin/auth/login', 401, 'INVALID_CREDENTIALS', 'The email or password is incorrect.');
    await fixture.whenStable();
    fixture.detectChanges();

    expect(el.querySelector('[data-testid="login-error"]')?.textContent).toContain('The email or password is incorrect.');
    expect(TestBed.inject(AuthService).isSignedIn()).toBe(false);
  });

  it('stores the session and opens the dashboard', async () => {
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(LoginPage);
    fixture.detectChanges();
    fill(fixture.nativeElement, 'mod@test.local', 'right-pass-1');
    fixture.detectChanges();
    (fixture.nativeElement.querySelector('button[type="submit"]') as HTMLButtonElement).click();

    const request = http.expectOne('/api/v1/admin/auth/login');
    expect(request.request.headers.has('Authorization')).toBe(false);
    request.flush(
      ok({
        accessToken: 'jwt',
        expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
        admin: { id: 'a1', email: 'mod@test.local', displayName: 'Mod', role: 'MODERATOR', status: 'ACTIVE', createdAt: '' },
      }),
    );
    await fixture.whenStable();

    const auth = TestBed.inject(AuthService);
    expect(auth.isSignedIn()).toBe(true);
    expect(auth.token()).toBe('jwt');
    expect(navigate).toHaveBeenCalledWith(['/']);
  });
});
