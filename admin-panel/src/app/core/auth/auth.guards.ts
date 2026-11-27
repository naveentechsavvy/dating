import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AdminRole, AuthService } from './auth.service';

/** Pages behind sign-in. */
export const signedInGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.token() ? true : inject(Router).createUrlTree(['/login']);
};

/** The sign-in page, only while signed out. */
export const signedOutGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.token() ? inject(Router).createUrlTree(['/']) : true;
};

/**
 * Hides pages an admin's role can't use. This is only for navigation: the API checks roles itself on every
 * request, so a hidden page could never be used anyway.
 */
export function roleGuard(...roles: AdminRole[]): CanActivateFn {
  return () => {
    const role = inject(AuthService).role();
    return role !== null && roles.includes(role) ? true : inject(Router).createUrlTree(['/']);
  };
}
