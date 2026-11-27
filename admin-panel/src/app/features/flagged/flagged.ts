import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AdminApi, FlaggedAccount } from '../../core/admin/admin-api';
import { toApiError } from '../../core/api/api-client';
import { label } from '../../shared/formatting';

/**
 * Accounts the automatic rules flagged: liking very fast, reported by several people, sending messages after
 * a "may be hurtful" warning, or pasting the same message into many chats. A flag is only a pointer for a
 * moderator; nothing happens to the account until someone opens it and acts.
 */
@Component({
  selector: 'app-flagged',
  imports: [RouterLink],
  template: `
    <section class="page">
      <header class="page__header">
        <div>
          <h1>Flagged accounts</h1>
          <p class="page__subtitle">
            Found by automatic rules. Open an account to review it; flags never act on their own.
          </p>
        </div>
        <button class="btn btn--secondary" type="button" (click)="load()">Refresh</button>
      </header>
      @if (error(); as message) {
        <p class="alert" role="alert">{{ message }}</p>
      }
      <details class="card rules">
        <summary>How accounts get flagged</summary>
        <ul>
          <li>Liked 100 or more people in one hour (possible bot).</li>
          <li>Reported by 3 or more different people in 30 days.</li>
          <li>Sent 3 or more messages in 7 days after a "this may be hurtful" warning.</li>
          <li>
            Sent the same message (20+ characters) to 5 or more matches in 24 hours (possible spam
            or scam).
          </li>
        </ul>
      </details>
      <div class="table-wrap">
        <table class="table" data-testid="flagged">
          <thead>
            <tr>
              <th>Account</th>
              <th>Status</th>
              <th>Why</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            @for (f of items(); track f.id) {
              <tr>
                <td>
                  <strong>{{ f.displayName ?? 'No profile' }}</strong>
                  <div class="muted small">{{ f.email ?? f.phone }}</div>
                </td>
                <td>{{ label(f.status) }}</td>
                <td>
                  <ul class="reasons">
                    @for (r of f.reasons; track r) {
                      <li>{{ r }}</li>
                    }
                  </ul>
                </td>
                <td><a class="link-button" [routerLink]="['/users', f.id]">Review</a></td>
              </tr>
            } @empty {
              <tr>
                <td colspan="4" class="empty">
                  {{ loaded() ? 'No flagged accounts. All clear.' : 'Loading…' }}
                </td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    </section>
  `,
  styles: `
    .rules {
      margin-bottom: var(--space-4);
      padding: var(--space-3) var(--space-4);
    }
    .rules summary {
      cursor: pointer;
      font-weight: 600;
    }
    .rules ul {
      margin: var(--space-2) 0 0;
      padding-left: 1.25rem;
      color: var(--color-ink-muted);
    }
    .reasons {
      margin: 0;
      padding-left: 1rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FlaggedPage {
  private readonly api = inject(AdminApi);
  protected readonly label = label;
  protected readonly items = signal<FlaggedAccount[]>([]);
  protected readonly loaded = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.load();
  }

  protected load(): void {
    this.error.set(null);
    this.api.flagged().subscribe({
      next: (items) => {
        this.items.set(items);
        this.loaded.set(true);
      },
      error: (e: unknown) => this.error.set(toApiError(e).message),
    });
  }
}
