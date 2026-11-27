import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AdminApi, Report, ReportStatus } from '../../core/admin/admin-api';
import { toApiError } from '../../core/api/api-client';
import { AuthService } from '../../core/auth/auth.service';
import { label, tone } from '../../shared/formatting';

@Component({
  selector: 'app-reports',
  imports: [DatePipe, RouterLink],
  template: `
    <section class="page">
      <header class="page__header">
        <h1>Reports</h1>
        <select class="input status" aria-label="Status" (change)="setStatus($any($event.target).value)">
          <option value="OPEN">Open</option>
          <option value="IN_REVIEW">In review</option>
          <option value="RESOLVED">Resolved</option>
          <option value="DISMISSED">Dismissed</option>
          <option value="">All</option>
        </select>
      </header>
      @if (error(); as message) {
        <p class="alert" role="alert">{{ message }}</p>
      }
      <div class="split">
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Reported</th><th>Reason</th><th>Status</th><th>When</th></tr></thead>
            <tbody>
              @for (r of items(); track r.id) {
                <tr [class.is-selected]="selected()?.id === r.id">
                  <td><button class="link-button" (click)="selected.set(r)">{{ r.reportedName || 'Deleted account' }}</button></td>
                  <td>{{ label(r.reason) }}</td>
                  <td><span class="badge badge--{{ tone(r.status) }}">{{ label(r.status) }}</span></td>
                  <td>{{ r.createdAt | date: 'short' }}</td>
                </tr>
              } @empty {
                <tr><td colspan="4" class="empty">No reports here.</td></tr>
              }
            </tbody>
          </table>
        </div>
        @if (selected(); as r) {
          <section class="card form" data-testid="report-detail">
            <h2>{{ label(r.reason) }}</h2>
            <dl class="facts">
              <dt>Reported user</dt>
              <dd>
                @if (r.reportedUserId) {
                  <a [routerLink]="['/users', r.reportedUserId]">{{ r.reportedName || r.reportedUserId }}</a>
                } @else {
                  Deleted account
                }
              </dd>
              <dt>Status</dt><dd>{{ label(r.status) }}</dd>
              <dt>Assigned to</dt><dd>{{ r.assignedAdminEmail || 'Nobody' }}</dd>
              <dt>Reporter says</dt><dd>{{ r.details || '–' }}</dd>
            </dl>
            <div>
              <p class="small muted">Evidence captured when the report was made</p>
              <pre class="json">{{ evidence() }}</pre>
            </div>
            @if (auth.canModerate() && (r.status === 'OPEN' || r.status === 'IN_REVIEW')) {
              @if (r.status === 'OPEN') {
                <button class="btn btn--secondary" (click)="assign(r)">Take this report</button>
              }
              <label class="field">
                <span>Note</span>
                <textarea class="input" rows="2" maxlength="1000" [value]="note()"
                  (input)="note.set($any($event.target).value)"></textarea>
              </label>
              <div class="toolbar">
                <button class="btn" (click)="close(r, 'RESOLVED')">Mark resolved</button>
                <button class="btn btn--secondary" (click)="close(r, 'DISMISSED')">Dismiss</button>
              </div>
              <p class="muted small">To warn, suspend or ban, open the reported user.</p>
            }
          </section>
        }
      </div>
    </section>
  `,
  styles: `.status { width: auto; }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReportsPage {
  private readonly api = inject(AdminApi);
  protected readonly auth = inject(AuthService);
  protected readonly label = label;
  protected readonly tone = tone;

  protected readonly status = signal<ReportStatus | ''>('OPEN');
  protected readonly items = signal<Report[]>([]);
  protected readonly selected = signal<Report | null>(null);
  protected readonly note = signal('');
  protected readonly error = signal<string | null>(null);
  protected readonly evidence = computed(() => {
    const raw = this.selected()?.evidenceJson;
    if (!raw) {
      return 'None';
    }
    try {
      return JSON.stringify(JSON.parse(raw), null, 2);
    } catch {
      return raw;
    }
  });

  constructor() {
    this.load();
  }

  protected setStatus(status: ReportStatus | ''): void {
    this.status.set(status);
    this.selected.set(null);
    this.load();
  }

  protected assign(r: Report): void {
    this.api.assignReport(r.id).subscribe({
      next: (updated) => this.replace(updated),
      error: (e: unknown) => this.error.set(toApiError(e).message),
    });
  }

  protected close(r: Report, outcome: 'RESOLVED' | 'DISMISSED'): void {
    this.api.closeReport(r.id, outcome, this.note()).subscribe({
      next: () => {
        this.note.set('');
        this.selected.set(null);
        this.load();
      },
      error: (e: unknown) => this.error.set(toApiError(e).message),
    });
  }

  private replace(updated: Report): void {
    this.items.update((list) => list.map((r) => (r.id === updated.id ? updated : r)));
    this.selected.set(updated);
  }

  private load(): void {
    this.error.set(null);
    this.api.reports(this.status(), 0).subscribe({
      next: (page) => this.items.set(page.items),
      error: (e: unknown) => this.error.set(toApiError(e).message),
    });
  }
}
