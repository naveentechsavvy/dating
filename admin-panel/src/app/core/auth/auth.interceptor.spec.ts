import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { ApiClient } from '../api/api-client';
import { fail, signInAs } from '../../testing';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';

describe('authInterceptor', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    signInAs('MODERATOR');
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
  });

  afterEach(() => {
    http.verify();
    sessionStorage.clear();
  });

  it('sends the admin token', () => {
    TestBed.inject(ApiClient).get('/admin/dashboard').subscribe();
    const req = http.expectOne('/api/v1/admin/dashboard');
    expect(req.request.headers.get('Authorization')).toBe('Bearer test-token');
    req.flush({ success: true, data: {}, timestamp: '' });
  });

  it('ends the session when the token is rejected', () => {
    const auth = TestBed.inject(AuthService);
    TestBed.inject(ApiClient).get('/admin/dashboard').subscribe({ error: () => undefined });

    fail(http, '/api/v1/admin/dashboard', 401, 'UNAUTHORIZED', 'Authentication is required.');

    expect(auth.isSignedIn()).toBe(false);
    expect(sessionStorage.getItem('admin.session')).toBeNull();
  });

  it('keeps the session when a role is missing (403)', () => {
    const auth = TestBed.inject(AuthService);
    TestBed.inject(ApiClient).get('/admin/plans').subscribe({ error: () => undefined });

    fail(http, '/api/v1/admin/plans', 403, 'FORBIDDEN', 'You do not have permission to perform this action.');

    expect(auth.isSignedIn()).toBe(true);
  });
});
