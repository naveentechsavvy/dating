import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AdminApi, PhotoModeration, UserAction, UserDetail } from '../../core/admin/admin-api';
import { toApiError } from '../../core/api/api-client';
import { AuthService } from '../../core/auth/auth.service';
import { SecureImage } from '../../shared/secure-image';
import { label, tone } from '../../shared/formatting';

@Component({
  selector: 'app-user-detail',
  imports: [RouterLink, DatePipe, SecureImage],
  template: `
    <section class="page">
      <header class="page__header">
        <div>
          <a routerLink="/users" class="small">← Users</a>
          <h1>{{ detail()?.profile?.displayName || 'User' }}</h1>
        </div>
        @if (detail(); as d) {
          <span class="badge badge--{{ tone(d.account.status) }}">{{ label(d.account.status) }}</span>
        }
      </header>
      @if (error(); as message) {
        <p class="alert" role="alert">{{ message }}</p>
      }
      @if (notice(); as message) {
        <p class="alert alert--success" role="status">{{ message }}</p>
      }
      @if (detail(); as d) {
        <div class="split">
          <div class="page">
            <section class="card">
              <h2>Account</h2>
              <dl class="facts">
                <dt>User id</dt><dd class="small">{{ d.account.id }}</dd>
                <dt>Email</dt><dd>{{ d.account.email || '–' }}</dd>
                <dt>Phone</dt><dd>{{ d.account.phone || '–' }}</dd>
                <dt>Joined</dt><dd>{{ d.account.createdAt | date: 'medium' }}</dd>
                <dt>Last sign-in</dt><dd>{{ (d.account.lastLoginAt | date: 'medium') || '–' }}</dd>
                <dt>Reports against</dt><dd>{{ d.account.reportCount }}</dd>
                <dt>Verified</dt>
                <dd>{{ d.verification.verified ? 'Yes' : label(d.verification.status || 'NOT_REQUESTED') }}</dd>
              </dl>
            </section>
            @if (d.profile; as p) {
              <section class="card">
                <h2>Profile</h2>
                <dl class="facts">
                  <dt>Born</dt><dd>{{ p.birthDate | date: 'mediumDate' }}</dd>
                  <dt>Gender</dt><dd>{{ label(p.gender) }}</dd>
                  <dt>City</dt><dd>{{ p.city || '–' }}</dd>
                  <dt>Visibility</dt><dd>{{ label(p.visibility) }}</dd>
                  <dt>Bio</dt><dd>{{ p.bio || '–' }}</dd>
                </dl>
              </section>
            }
            @if (auth.canModerate()) {
              <section class="card form">
                <h2>Account action</h2>
                <label class="field">
                  <span>Reason (shown to the user)</span>
                  <textarea class="input" rows="3" maxlength="1000" [value]="note()"
                    (input)="note.set($any($event.target).value)"></textarea>
                </label>
                <div class="toolbar">
                  <button class="btn btn--secondary" [disabled]="busy()" (click)="act('WARN')">Warn</button>
                  @if (d.account.status === 'SUSPENDED' || d.account.status === 'BANNED') {
                    <button class="btn" [disabled]="busy()" (click)="act('REINSTATE')">Reinstate</button>
                  } @else {
                    <button class="btn btn--danger" [disabled]="busy()" (click)="act('SUSPEND')">Suspend</button>
                    @if (auth.isSuperAdmin()) {
                      <button class="btn btn--danger" [disabled]="busy()" (click)="act('BAN')">Ban</button>
                    }
                  }
                </div>
                <p class="muted small">Suspending or banning signs the user out on every device at once.</p>
              </section>
            }
          </div>
          <div class="page">
            <section class="card">
              <h2>Photos</h2>
              <div class="photos">
                @for (photo of d.photos; track photo.id) {
                  <figure class="photo">
                    <app-secure-image [path]="'/admin/photos/' + photo.id" [alt]="'Photo ' + (photo.position + 1)" />
                    <figcaption>
                      <span class="badge badge--{{ tone(photo.moderationStatus) }}">{{ label(photo.moderationStatus) }}</span>
                      @if (auth.canModerate()) {
                        @if (photo.moderationStatus !== 'APPROVED') {
                          <button class="link-button small" (click)="moderate(photo.id, 'APPROVED')">Approve</button>
                        }
                        @if (photo.moderationStatus !== 'REJECTED') {
                          <button class="link-button small" (click)="moderate(photo.id, 'REJECTED')">Reject</button>
                        }
                      }
                    </figcaption>
                  </figure>
                } @empty {
                  <p class="muted">No photos.</p>
                }
              </div>
            </section>
            <section class="card">
              <h2>Moderation history</h2>
              @for (entry of d.moderationHistory; track entry.id) {
                <p class="small">
                  <strong>{{ label(entry.action) }}</strong> · {{ entry.createdAt | date: 'medium' }}
                  · {{ entry.adminEmail || 'admin' }}
                  @if (entry.note) {
                    <br /><span class="muted">{{ entry.note }}</span>
                  }
                </p>
              } @empty {
                <p class="muted">No moderation actions.</p>
              }
            </section>
          </div>
        </div>
      } @else if (!error()) {
        <p class="muted">Loading…</p>
      }
    </section>
  `,
  styles: `
    .photo { margin: 0; display: grid; gap: var(--space-1); }
    .photo app-secure-image { aspect-ratio: 3 / 4; }
    .photo figcaption { display: flex; flex-wrap: wrap; gap: var(--space-2); align-items: center; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UserDetailPage {
  private readonly api = inject(AdminApi);
  protected readonly auth = inject(AuthService);
  protected readonly label = label;
  protected readonly tone = tone;

  /** Route parameter. */
  readonly id = input.required<string>();

  protected readonly detail = signal<UserDetail | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly note = signal('');
  protected readonly busy = signal(false);

  constructor() {
    effect(() => this.load(this.id()));
  }

  private load(id: string): void {
    this.api.user(id).subscribe({
      next: (d) => this.detail.set(d),
      error: (e: unknown) => this.error.set(toApiError(e).message),
    });
  }

  protected act(action: UserAction): void {
    const labels: Record<UserAction, string> = {
      WARN: 'Send a warning',
      SUSPEND: 'Suspend this user',
      BAN: 'Ban this user permanently',
      REINSTATE: 'Reinstate this user',
    };
    if (!confirm(`${labels[action]}?`)) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.notice.set(null);
    this.api.userAction(this.id(), action, this.note()).subscribe({
      next: (d) => {
        this.detail.set(d);
        this.note.set('');
        this.notice.set(`${label(action)}: done.`);
        this.busy.set(false);
      },
      error: (e: unknown) => {
        this.error.set(toApiError(e).details);
        this.busy.set(false);
      },
    });
  }

  protected moderate(photoId: string, status: PhotoModeration): void {
    this.api.moderatePhoto(photoId, status).subscribe({
      next: () => this.load(this.id()),
      error: (e: unknown) => this.error.set(toApiError(e).message),
    });
  }
}
