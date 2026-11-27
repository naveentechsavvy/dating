import { Routes } from '@angular/router';
import { roleGuard, signedInGuard, signedOutGuard } from './core/auth/auth.guards';

export const routes: Routes = [
  {
    path: 'login',
    title: 'Sign in · Admin',
    canActivate: [signedOutGuard],
    loadComponent: () => import('./features/login/login').then((m) => m.LoginPage),
  },
  {
    path: '',
    canActivate: [signedInGuard],
    children: [
      {
        path: '',
        title: 'Dashboard · Admin',
        loadComponent: () => import('./features/dashboard/dashboard').then((m) => m.DashboardPage),
      },
      {
        path: 'users',
        title: 'Users · Admin',
        loadComponent: () => import('./features/users/users').then((m) => m.UsersPage),
      },
      {
        path: 'users/:id',
        title: 'User · Admin',
        loadComponent: () => import('./features/users/user-detail').then((m) => m.UserDetailPage),
      },
      {
        path: 'verifications',
        title: 'Verifications · Admin',
        loadComponent: () => import('./features/verifications/verifications').then((m) => m.VerificationsPage),
      },
      {
        path: 'reports',
        title: 'Reports · Admin',
        loadComponent: () => import('./features/reports/reports').then((m) => m.ReportsPage),
      },
      {
        path: 'flagged',
        title: 'Flagged · Admin',
        loadComponent: () => import('./features/flagged/flagged').then((m) => m.FlaggedPage),
      },
      {
        path: 'content',
        title: 'Content · Admin',
        loadComponent: () => import('./features/content/content').then((m) => m.ContentPage),
      },
      {
        path: 'plans',
        title: 'Plans · Admin',
        canActivate: [roleGuard('SUPER_ADMIN')],
        loadComponent: () => import('./features/plans/plans').then((m) => m.PlansPage),
      },
      {
        path: 'admins',
        title: 'Admins · Admin',
        canActivate: [roleGuard('SUPER_ADMIN')],
        loadComponent: () => import('./features/admins/admins').then((m) => m.AdminsPage),
      },
      {
        path: 'audit',
        title: 'Audit log · Admin',
        canActivate: [roleGuard('SUPER_ADMIN')],
        loadComponent: () => import('./features/audit/audit').then((m) => m.AuditPage),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
