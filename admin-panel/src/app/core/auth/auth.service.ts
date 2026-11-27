import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, tap } from 'rxjs';
import { ApiClient } from '../api/api-client';

export type AdminRole = 'SUPER_ADMIN' | 'MODERATOR' | 'SUPPORT';

export interface AdminUser {
  id: string;
  email: string;
  displayName: string;
  role: AdminRole;
  status: 'ACTIVE' | 'DISABLED';
  lastLoginAt?: string;
  createdAt: string;
}

interface LoginResult {
  accessToken: string;
  expiresAt: string;
  admin: AdminUser;
}

interface StoredSession {
  token: string;
  expiresAt: string;
  admin: AdminUser;
}

const STORAGE_KEY = 'admin.session';

/**
 * The signed-in admin. The token lives in sessionStorage (cleared when the browser tab closes) and expires
 * after 2 hours; there is no refresh token, so admins simply sign in again.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly api = inject(ApiClient);
  private readonly router = inject(Router);

  private readonly session = signal<StoredSession | null>(readStored());

  readonly admin = computed(() => this.session()?.admin ?? null);
  readonly isSignedIn = computed(() => this.session() !== null);
  readonly role = computed(() => this.session()?.admin.role ?? null);
  /** Moderators and super admins can change things; support staff can only look. */
  readonly canModerate = computed(() => this.role() === 'SUPER_ADMIN' || this.role() === 'MODERATOR');
  readonly isSuperAdmin = computed(() => this.role() === 'SUPER_ADMIN');

  token(): string | null {
    const s = this.session();
    if (s && new Date(s.expiresAt).getTime() <= Date.now()) {
      this.clear();
      return null;
    }
    return s?.token ?? null;
  }

  login(email: string, password: string): Observable<LoginResult> {
    return this.api.post<LoginResult>('/admin/auth/login', { email, password }).pipe(
      tap((result) =>
        this.store({ token: result.accessToken, expiresAt: result.expiresAt, admin: result.admin }),
      ),
    );
  }

  logout(): void {
    this.clear();
    void this.router.navigate(['/login']);
  }

  /** Called when the API rejects the token (expired or the admin was disabled). */
  sessionEnded(): void {
    if (this.session()) {
      this.clear();
      void this.router.navigate(['/login'], { queryParams: { expired: 1 } });
    }
  }

  private store(session: StoredSession): void {
    this.session.set(session);
    try {
      sessionStorage.setItem(STORAGE_KEY, JSON.stringify(session));
    } catch {
      // Storage unavailable (private mode): the session lasts until reload.
    }
  }

  private clear(): void {
    this.session.set(null);
    try {
      sessionStorage.removeItem(STORAGE_KEY);
    } catch {
      // ignore
    }
  }
}

function readStored(): StoredSession | null {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY);
    const parsed = raw ? (JSON.parse(raw) as StoredSession) : null;
    return parsed && new Date(parsed.expiresAt).getTime() > Date.now() ? parsed : null;
  } catch {
    return null;
  }
}
