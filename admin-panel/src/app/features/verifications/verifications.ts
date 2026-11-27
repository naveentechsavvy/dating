import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AdminApi, UserDetail, VerificationItem, VerificationStatus } from '../../core/admin/admin-api';
import { toApiError } from '../../core/api/api-client';
import { AuthService } from '../../core/auth/auth.service';
import { SecureImage } from '../../shared/secure-image';
import { label } from '../../shared/formatting';

/** Selfie review: compare the selfie with the profile photos, then approve or reject with a reason. */
@Component({
  selector: 'app-verifications',
  imports: [DatePipe, RouterLink, SecureImage],
  template: `
    <section class="page">
      <header class="page__header">
        <div>
          <h1>Verifications</h1>
          <p class="muted small">
            A manual check: does the selfie show the same person as the profile photos? This is not liveness detection.
          </p>
        </div>
        <select class="input status" aria-label="Status" (change)="setStatus($any($event.target).value)">
          @for (s of statuses; track s) {
            <option [value]="s" [selected]="s === status()">{{ label(s) }}</option>
          }
        </select>
      </header>
      @if (error(); as message) {
        <p class="alert" role="alert">{{ message }}</p>
      }
      <div class="split">
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Submitted</th><th>Status</th><th></th></tr></thead>
            <tbody>
              @for (item of items(); track item.requestId) {
                <tr [class.is-selected]="selected()?.requestId === item.requestId">
                  <td>{{ item.submittedAt | date: 'medium' }}</td>
                  <td>{{ label(item.status) }}</td>
                  <td><button class="link-button" (click)="select(item)">Review</button></td>
                </tr>
              } @empty {
                <tr><td colspan="3" class="empty">Nothing waiting.</td></tr>
              }
            </tbody>
          </table>
        </div>
        @if (selected(); as item) {
          <section class="card form" data-testid="review">
            <h2>Review</h2>
            <div class="compare">
              <figure>
                <app-secure-image [path]="'/admin/verifications/' + item.requestId + '/selfie'" alt="Selfie" />
                <figcaption class="small muted">Selfie</figcaption>
              </figure>
              @for (photo of user()?.photos ?? []; track photo.id) {
                <figure>
                  <app-secure-image [path]="'/admin/photos/' + photo.id" alt="Profile photo" />
                  <figcaption class="small muted">Profile photo {{ photo.position + 1 }}</figcaption>
                </figure>
              }
            </div>
            <a class="small" [routerLink]="['/users', item.userId]">Open user</a>
            @if (item.status === 'PENDING' && auth.canModerate()) {
              <label class="field">
                <span>Reason if rejecting (the user sees it)</span>
                <input class="input" maxlength="500" [value]="reason()" (input)="reason.set($any($event.target).value)" />
              </label>
              <div class="toolbar">
                <button class="btn" [disabled]="busy()" (click)="decide(true)">Approve</button>
                <button class="btn btn--danger" [disabled]="busy() || !reason().trim()" (click)="decide(false)">
                  Reject
                </button>
              </div>
            } @else if (item.rejectionReason) {
              <p class="muted">Rejected: {{ item.rejectionReason }}</p>
            }
          </section>
        }
      </div>
    </section>
  `,
  styles: `
    .status { width: auto; }
    .compare { display: grid; gap: var(--space-3); grid-template-columns: repeat(auto-fill, minmax(140px, 1fr)); }
    .compare figure { margin: 0; }
    .compare app-secure-image { aspect-ratio: 3 / 4; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VerificationsPage {
  private readonly api = inject(AdminApi);
  protected readonly auth = inject(AuthService);
  protected readonly label = label;
  protected readonly statuses: VerificationStatus[] = ['PENDING', 'APPROVED', 'REJECTED'];

  protected readonly status = signal<VerificationStatus>('PENDING');
  protected readonly items = signal<VerificationItem[]>([]);
  protected readonly selected = signal<VerificationItem | null>(null);
  protected readonly user = signal<UserDetail | null>(null);
  protected readonly reason = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.load();
  }

  protected setStatus(status: VerificationStatus): void {
    this.status.set(status);
    this.selected.set(null);
    this.load();
  }

  protected select(item: VerificationItem): void {
    this.selected.set(item);
    this.reason.set('');
    this.user.set(null);
    this.api.user(item.userId).subscribe({ next: (u) => this.user.set(u), error: () => this.user.set(null) });
  }

  protected decide(approve: boolean): void {
    const item = this.selected();
    if (!item) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.api.decideVerification(item.requestId, approve, approve ? undefined : this.reason()).subscribe({
      next: () => {
        this.busy.set(false);
        this.selected.set(null);
        this.load();
      },
      error: (e: unknown) => {
        this.error.set(toApiError(e).details);
        this.busy.set(false);
      },
    });
  }

  private load(): void {
    this.api.verifications(this.status(), 0).subscribe({
      next: (page) => this.items.set(page.items),
      error: (e: unknown) => this.error.set(toApiError(e).message),
    });
  }
}
