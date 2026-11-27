import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { AdminApi, AuditEntry } from '../../core/admin/admin-api';
import { toApiError } from '../../core/api/api-client';
import { label } from '../../shared/formatting';

/** Append-only record of admin actions (and account deletions). */
@Component({
  selector: 'app-audit',
  imports: [DatePipe],
  template: `
    <section class="page">
      <header class="page__header">
        <h1>Audit log</h1>
        <form class="toolbar" (submit)="$event.preventDefault(); load(0)">
          <input class="input" placeholder="Action, e.g. USER_SUSPEND" aria-label="Filter by action"
            [value]="action()" (input)="action.set($any($event.target).value)" />
          <button class="btn btn--secondary" type="submit">Filter</button>
        </form>
      </header>
      @if (error(); as message) {
        <p class="alert" role="alert">{{ message }}</p>
      }
      <div class="table-wrap"><table class="table">
        <thead><tr><th>When</th><th>Who</th><th>Action</th><th>On</th><th>Details</th></tr></thead>
        <tbody>
          @for (e of entries(); track e.id) {
            <tr>
              <td>{{ e.createdAt | date: 'medium' }}</td>
              <td>{{ e.actorEmail || label(e.actorType) }}</td>
              <td>{{ label(e.action) }}</td>
              <td class="small">{{ label(e.entityType) }} {{ e.entityId }}</td>
              <td class="small muted">{{ e.metadataJson }}</td>
            </tr>
          } @empty {
            <tr><td colspan="5" class="empty">No entries.</td></tr>
          }
        </tbody>
      </table></div>
      <div class="pager">
        <span class="muted small">{{ total() }} entries</span>
        <button class="btn btn--secondary btn--small" [disabled]="page() === 0" (click)="load(page() - 1)">Previous</button>
        <button class="btn btn--secondary btn--small" [disabled]="(page() + 1) * 50 >= total()" (click)="load(page() + 1)">
          Next
        </button>
      </div>
    </section>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AuditPage {
  private readonly api = inject(AdminApi);
  protected readonly label = label;
  protected readonly action = signal('');
  protected readonly entries = signal<AuditEntry[]>([]);
  protected readonly total = signal(0);
  protected readonly page = signal(0);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.load(0);
  }

  protected load(page: number): void {
    this.error.set(null);
    this.api.audit(this.action().trim().toUpperCase(), page).subscribe({
      next: (result) => {
        this.entries.set(result.items);
        this.total.set(result.total);
        this.page.set(page);
      },
      error: (e: unknown) => this.error.set(toApiError(e).message),
    });
  }
}
