import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AdminApi, Dashboard } from '../../core/admin/admin-api';
import { toApiError } from '../../core/api/api-client';
import { Icon, IconName } from '../../shared/icon';

interface Kpi {
  label: string;
  value: string;
  hint?: string;
  icon: IconName;
  tone: 'primary' | 'success' | 'info' | 'warning' | 'neutral';
}

@Component({
  selector: 'app-dashboard',
  imports: [RouterLink, DatePipe, Icon],
  template: `
    <section class="page">
      <header class="page__header">
        <div>
          <h1>Dashboard</h1>
          <p class="page__subtitle">
            Moderation queues and activity at a glance.
            @if (loadedAt(); as at) {
              <span class="small">Updated {{ at | date: 'shortTime' }}.</span>
            }
          </p>
        </div>
        <button
          type="button"
          class="btn btn--secondary btn--small"
          [disabled]="loading()"
          (click)="load()"
        >
          <app-icon name="refresh" [size]="18" />{{ loading() ? 'Refreshing…' : 'Refresh' }}
        </button>
      </header>

      @if (error(); as message) {
        <p class="alert" role="alert">{{ message }}</p>
      }

      @if (data(); as d) {
        <section aria-labelledby="queues-title">
          <h2 id="queues-title" class="section-title">Needs attention</h2>
          <div class="queues" data-testid="stats">
            <a
              class="card queue"
              routerLink="/verifications"
              [class.queue--busy]="d.stats.pendingSelfieReviews > 0"
            >
              <span class="queue__icon"><app-icon name="camera" /></span>
              <span class="queue__body">
                <span class="queue__label">Selfies waiting for review</span>
                <strong class="queue__value">{{ d.stats.pendingSelfieReviews }}</strong>
              </span>
              <span class="queue__cta">
                {{ d.stats.pendingSelfieReviews > 0 ? 'Review' : 'All clear'
                }}<app-icon name="arrow" [size]="16" />
              </span>
            </a>
            <a
              class="card queue"
              routerLink="/reports"
              [class.queue--busy]="d.stats.openReports > 0"
            >
              <span class="queue__icon"><app-icon name="flag" /></span>
              <span class="queue__body">
                <span class="queue__label">Open reports</span>
                <strong class="queue__value">{{ d.stats.openReports }}</strong>
              </span>
              <span class="queue__cta">
                {{ d.stats.openReports > 0 ? 'Review' : 'All clear'
                }}<app-icon name="arrow" [size]="16" />
              </span>
            </a>
            <a class="card queue" routerLink="/flagged" [class.queue--busy]="d.flaggedAccounts > 0">
              <span class="queue__icon"><app-icon name="warning" /></span>
              <span class="queue__body">
                <span class="queue__label">Flagged accounts</span>
                <strong class="queue__value">{{ d.flaggedAccounts }}</strong>
              </span>
              <span class="queue__cta">
                {{ d.flaggedAccounts > 0 ? 'Review' : 'All clear'
                }}<app-icon name="arrow" [size]="16" />
              </span>
            </a>
          </div>
        </section>

        <section aria-labelledby="activity-title">
          <h2 id="activity-title" class="section-title">Community</h2>
          <div class="kpis">
            @for (kpi of kpis(); track kpi.label) {
              <div class="card kpi">
                <span class="kpi__icon" [attr.data-tone]="kpi.tone"
                  ><app-icon [name]="kpi.icon"
                /></span>
                <span class="kpi__label">{{ kpi.label }}</span>
                <strong class="kpi__value">{{ kpi.value }}</strong>
                @if (kpi.hint) {
                  <span class="kpi__hint">{{ kpi.hint }}</span>
                }
              </div>
            }
          </div>
        </section>

        <section class="card chart">
          <header class="chart__header">
            <div>
              <h2>Sign-ups</h2>
              <p class="muted small">Last 14 days</p>
            </div>
            <span class="chart__total"
              ><strong>{{ totalSignups() }}</strong> new accounts</span
            >
          </header>
          <div class="bars" role="img" [attr.aria-label]="chartLabel()">
            @for (day of d.signupsLast14Days; track day.date) {
              <div class="bars__col" [title]="(day.date | date: 'mediumDate') + ': ' + day.count">
                <span class="bars__value">{{ day.count > 0 ? day.count : '' }}</span>
                <span
                  class="bars__bar"
                  [class.bars__bar--empty]="day.count === 0"
                  [style.height.%]="day.count === 0 ? 0 : (day.count / maxSignups()) * 100"
                ></span>
                <span class="bars__day">{{ day.date | date: 'd MMM' }}</span>
              </div>
            }
          </div>
        </section>
      } @else if (!error()) {
        <div class="skeleton" aria-busy="true" aria-label="Loading">
          @for (i of [1, 2, 3, 4, 5, 6]; track i) {
            <div class="card skeleton__card"></div>
          }
        </div>
      }
    </section>
  `,
  styles: `
    .section-title {
      margin: 0 0 var(--space-3);
      font-size: 0.78rem;
      font-weight: 700;
      letter-spacing: 0.08em;
      text-transform: uppercase;
      color: var(--color-ink-muted);
    }

    /* Moderation queues */
    .queues {
      display: grid;
      gap: var(--space-4);
      grid-template-columns: repeat(auto-fit, minmax(280px, 1fr));
    }
    .queue {
      display: flex;
      align-items: center;
      gap: var(--space-4);
      color: inherit;
      text-decoration: none;
      transition:
        border-color 0.15s,
        transform 0.15s;
    }
    .queue:hover {
      border-color: var(--color-primary);
    }
    .queue__icon {
      display: inline-grid;
      place-items: center;
      width: 48px;
      height: 48px;
      flex: none;
      border-radius: 14px;
      background: var(--color-success-soft);
      color: var(--color-success);
    }
    .queue--busy .queue__icon {
      background: var(--color-warning-soft);
      color: var(--color-warning);
    }
    .queue__body {
      display: grid;
      flex: 1;
      min-width: 0;
    }
    .queue__label {
      color: var(--color-ink-muted);
      font-size: 0.9rem;
    }
    .queue__value {
      font-size: 2rem;
      line-height: 1.15;
      letter-spacing: -0.02em;
    }
    .queue__cta {
      display: inline-flex;
      align-items: center;
      gap: var(--space-1);
      padding: 6px var(--space-3);
      border-radius: 999px;
      font-size: 0.85rem;
      font-weight: 600;
      background: var(--color-success-soft);
      color: var(--color-success);
    }
    .queue--busy .queue__cta {
      background: var(--color-primary);
      color: var(--color-on-primary);
    }

    /* KPIs */
    .kpis {
      display: grid;
      gap: var(--space-4);
      grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
    }
    .kpi {
      display: grid;
      gap: 2px;
      padding: var(--space-4) var(--space-6) var(--space-6);
    }
    .kpi__icon {
      display: inline-grid;
      place-items: center;
      width: 36px;
      height: 36px;
      margin-bottom: var(--space-3);
      border-radius: 10px;
    }
    .kpi__icon[data-tone='primary'] {
      background: var(--color-primary-soft);
      color: var(--color-primary);
    }
    .kpi__icon[data-tone='success'] {
      background: var(--color-success-soft);
      color: var(--color-success);
    }
    .kpi__icon[data-tone='info'] {
      background: var(--color-info-soft);
      color: var(--color-info);
    }
    .kpi__icon[data-tone='warning'] {
      background: var(--color-warning-soft);
      color: var(--color-warning);
    }
    .kpi__icon[data-tone='neutral'] {
      background: var(--color-neutral-soft);
      color: var(--color-ink-muted);
    }
    .kpi__label {
      color: var(--color-ink-muted);
      font-size: 0.88rem;
    }
    .kpi__value {
      font-size: 1.75rem;
      line-height: 1.2;
      letter-spacing: -0.02em;
    }
    .kpi__hint {
      color: var(--color-ink-subtle);
      font-size: 0.8rem;
    }

    /* Chart */
    .chart__header {
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: var(--space-4);
    }
    .chart__header h2 {
      margin: 0;
    }
    .chart__header p {
      margin: 0;
    }
    .chart__total {
      color: var(--color-ink-muted);
      font-size: 0.9rem;
    }
    .chart__total strong {
      color: var(--color-ink);
      font-size: 1.25rem;
    }
    .bars {
      display: grid;
      grid-template-columns: repeat(14, 1fr);
      gap: var(--space-2);
      align-items: end;
      height: 200px;
      margin-top: var(--space-6);
      padding-bottom: var(--space-1);
      border-bottom: 1px solid var(--color-border);
    }
    .bars__col {
      display: grid;
      grid-template-rows: auto 1fr;
      height: 100%;
      text-align: center;
      font-size: 0.75rem;
      position: relative;
    }
    .bars__value {
      min-height: 1.2em;
      font-weight: 600;
      color: var(--color-ink);
    }
    .bars__bar {
      align-self: end;
      justify-self: center;
      width: min(36px, 100%);
      background: var(--color-primary);
      border-radius: 6px 6px 0 0;
      transition: height 0.3s;
    }
    .bars__bar--empty {
      height: 3px !important;
      background: var(--color-border);
      border-radius: 2px;
    }
    .bars__day {
      position: absolute;
      top: calc(100% + var(--space-2));
      left: 0;
      right: 0;
      color: var(--color-ink-subtle);
      white-space: nowrap;
    }
    .bars + * {
      margin-top: var(--space-6);
    }
    .chart {
      padding-bottom: calc(var(--space-6) + 1.5em);
    }

    /* Loading */
    .skeleton {
      display: grid;
      gap: var(--space-4);
      grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
    }
    .skeleton__card {
      height: 120px;
      background: linear-gradient(
        90deg,
        var(--color-surface),
        var(--color-neutral-soft),
        var(--color-surface)
      );
      background-size: 200% 100%;
      animation: shimmer 1.2s infinite;
    }
    @keyframes shimmer {
      to {
        background-position: -200% 0;
      }
    }
    @media (prefers-reduced-motion: reduce) {
      .skeleton__card {
        animation: none;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardPage {
  private readonly api = inject(AdminApi);

  protected readonly data = signal<Dashboard | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly loading = signal(false);
  protected readonly loadedAt = signal<Date | null>(null);

  protected readonly maxSignups = computed(() =>
    Math.max(1, ...(this.data()?.signupsLast14Days.map((d) => d.count) ?? [1])),
  );
  protected readonly totalSignups = computed(
    () => this.data()?.signupsLast14Days.reduce((sum, d) => sum + d.count, 0) ?? 0,
  );
  protected readonly chartLabel = computed(
    () =>
      'Sign-ups per day: ' +
      (this.data()
        ?.signupsLast14Days.map((d) => `${d.date} ${d.count}`)
        .join(', ') ?? ''),
  );

  protected readonly kpis = computed<Kpi[]>(() => {
    const d = this.data();
    if (!d) return [];
    const s = d.stats;
    const percent = (part: number) =>
      s.totalUsers > 0 ? `${Math.round((part / s.totalUsers) * 100)}% of all users` : undefined;
    return [
      {
        label: 'Users',
        value: `${s.totalUsers}`,
        hint: `${s.activeUsers} active`,
        icon: 'people',
        tone: 'primary',
      },
      {
        label: 'New in the last 7 days',
        value: `${s.newUsersLast7Days}`,
        icon: 'personAdd',
        tone: 'info',
      },
      {
        label: 'Complete profiles',
        value: `${s.completeProfiles}`,
        hint: percent(s.completeProfiles),
        icon: 'check',
        tone: 'success',
      },
      { label: 'Matches (7 days)', value: `${s.matchesLast7Days}`, icon: 'heart', tone: 'primary' },
      {
        label: 'Messages (24 hours)',
        value: `${s.messagesLast24Hours}`,
        icon: 'chat',
        tone: 'info',
      },
      { label: 'Active Premium', value: `${d.activeSubscriptions}`, icon: 'star', tone: 'warning' },
      {
        label: 'Suspended / banned',
        value: `${s.suspendedUsers} / ${s.bannedUsers}`,
        icon: 'block',
        tone: 'neutral',
      },
    ];
  });

  constructor() {
    this.load();
  }

  protected load(): void {
    this.error.set(null);
    this.loading.set(true);
    this.api.dashboard().subscribe({
      next: (d) => {
        this.data.set(d);
        this.loadedAt.set(new Date());
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.error.set(toApiError(e).message);
        this.loading.set(false);
      },
    });
  }
}
