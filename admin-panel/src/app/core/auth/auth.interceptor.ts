import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { AuthService } from './auth.service';

/**
 * Adds the admin token to API calls. A 401, or a 403 because this admin was disabled, ends the session and
 * returns to the sign-in page. A 403 for a missing role is left to the page to show.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  const isLogin = req.url.endsWith('/admin/auth/login');
  const token = isLogin ? null : auth.token();
  const request = token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;
  return next(request).pipe(
    catchError((err: unknown) => {
      if (!isLogin && err instanceof HttpErrorResponse) {
        const disabled = err.status === 403 && String(err.error?.error?.message ?? '').includes('disabled');
        if (err.status === 401 || disabled) {
          auth.sessionEnded();
        }
      }
      return throwError(() => err);
    }),
  );
};
