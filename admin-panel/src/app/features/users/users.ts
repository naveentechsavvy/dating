import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AdminApi, UserStatus, UserSummary } from '../../core/admin/admin-api';
import { toApiError } from '../../core/api/api-client';
import { label, tone } from '../../shared/formatting';

const STATUSES: UserStatus[] = ['ACTIVE', 'PENDING_VERIFICATION', 'DEACTIVATED', 'SUSPENDED', 'BANNED'];

@Component({
  selector: 'app-users',
  imports: [RouterLink, DatePipe],
  template: `
    <section class="page">
      <header class="page__header"><h1>Users</h1></header>
      <form class="toolbar" (submit)="$event.preventDefault(); search(0)">
        <input
          class="input search"
          type="search"
          placeholder="Email, phone, name or user id"
          aria-label="Search users"
          [value]="query()"
          (input)="query.set($any($event.target).value)"
        />
        <select class="input status" aria-label="Status" (change)="status.set($any($event.target).value); search(0)">
          <option value="">All statuses</option>
          @for (s of statuses; track s) {
            <option [value]="s">{{ label(s) }}</option>
          }
        </select>
        <button class="btn" type="submit">Search</button>
      </form>
      @if (error(); as message) {
        <p class="alert" role="alert">{{ message }}</p>
      }
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr><th>Name</th><th>Contact</th><th>Status</th><th>Reports</th><th>Joined</th></tr>
          </thead>
          <tbody>
            @for (u of users(); track u.id) {
              <tr>
                <td>
                  <a [routerLink]="['/users', u.id]">{{ u.displayName || '(no profile yet)' }}</a>
                  @if (u.verified) {
                    <span class="badge badge--success">Verified</span>
                  }
                </td>
                <td>{{ u.email || u.phone }}</td>
                <td><span class="badge badge--{{ tone(u.status) }}">{{ label(u.status) }}</span></td>
                <td>{{ u.reportCount }}</td>
                <td>{{ u.createdAt | date: 'mediumDate' }}</td>
              </tr>
            } @empty {
              <tr><td colspan="5" class="empty">{{ loading() ? 'Loading…' : 'No users found.' }}</td></tr>
            }
          </tbody>
        </table>
      </div>
      <div class="pager">
        <span class="muted small">{{ total() }} users</span>
        <button class="btn btn--secondary btn--small" [disabled]="page() === 0" (click)="search(page() - 1)">
          Previous
        </button>
        <button class="btn btn--secondary btn--small" [disabled]="(page() + 1) * 25 >= total()" (click)="search(page() + 1)">
          Next
        </button>
      </div>
    </section>
  `,
  styles: `
    .search { flex: 1 1 280px; width: auto; }
    .status { flex: 0 1 220px; width: auto; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UsersPage {
  private readonly api = inject(AdminApi);
  protected readonly statuses = STATUSES;
  protected readonly label = label;
  protected readonly tone = tone;

  protected readonly query = signal('');
  protected readonly status = signal<UserStatus | ''>('');
  protected readonly users = signal<UserSummary[]>([]);
  protected readonly total = signal(0);
  protected readonly page = signal(0);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.search(0);
  }

  protected search(page: number): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.users(this.query(), this.status(), page).subscribe({
      next: (result) => {
        this.users.set(result.items);
        this.total.set(result.total);
        this.page.set(page);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.error.set(toApiError(e).message);
        this.loading.set(false);
      },
    });
  }
}
