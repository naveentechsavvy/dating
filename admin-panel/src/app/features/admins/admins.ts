import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { AdminApi } from '../../core/admin/admin-api';
import { toApiError } from '../../core/api/api-client';
import { AdminRole, AdminUser, AuthService } from '../../core/auth/auth.service';
import { label } from '../../shared/formatting';

const ROLES: { role: AdminRole; help: string }[] = [
  { role: 'SUPPORT', help: 'Can look at everything, change nothing' },
  { role: 'MODERATOR', help: 'Reviews selfies and reports, suspends users, edits content' },
  { role: 'SUPER_ADMIN', help: 'Everything, including bans, plans, admins and the audit log' },
];

@Component({
  selector: 'app-admins',
  imports: [ReactiveFormsModule, DatePipe],
  template: `
    <section class="page">
      <header class="page__header"><h1>Admins</h1></header>
      @if (error(); as message) {
        <p class="alert" role="alert">{{ message }}</p>
      }
      <form class="card form" [formGroup]="form" (ngSubmit)="create()">
        <h2>Add an admin</h2>
        <div class="grid">
          <label class="field"><span>Email</span><input class="input" type="email" formControlName="email" /></label>
          <label class="field"><span>Name</span><input class="input" formControlName="displayName" /></label>
          <label class="field"><span>Role</span>
            <select class="input" formControlName="role">
              @for (r of roles; track r.role) { <option [value]="r.role">{{ label(r.role) }}</option> }
            </select></label>
          <label class="field"><span>Temporary password</span>
            <input class="input" type="password" formControlName="password" autocomplete="new-password" /></label>
        </div>
        <p class="muted small">{{ roleHelp(form.controls.role.value) }}. Passwords need 8+ characters with a letter and a number.</p>
        <button class="btn" type="submit" [disabled]="form.invalid">Add admin</button>
      </form>
      <div class="table-wrap"><table class="table">
        <thead><tr><th>Admin</th><th>Role</th><th>Status</th><th>Last sign-in</th><th></th></tr></thead>
        <tbody>
          @for (a of admins(); track a.id) {
            <tr>
              <td>{{ a.displayName }} <span class="muted small">· {{ a.email }}</span></td>
              <td>
                <select class="input" [disabled]="a.id === auth.admin()?.id" [attr.aria-label]="'Role of ' + a.email"
                  (change)="update(a, $any($event.target).value, a.status === 'ACTIVE')">
                  @for (r of roles; track r.role) {
                    <option [value]="r.role" [selected]="r.role === a.role">{{ label(r.role) }}</option>
                  }
                </select>
              </td>
              <td>{{ label(a.status) }}</td>
              <td>{{ (a.lastLoginAt | date: 'short') || 'Never' }}</td>
              <td>
                @if (a.id !== auth.admin()?.id) {
                  <button class="link-button" (click)="update(a, a.role, a.status !== 'ACTIVE')">
                    {{ a.status === 'ACTIVE' ? 'Disable' : 'Enable' }}
                  </button>
                }
              </td>
            </tr>
          }
        </tbody>
      </table></div>
    </section>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdminsPage {
  private readonly api = inject(AdminApi);
  protected readonly auth = inject(AuthService);
  protected readonly label = label;
  protected readonly roles = ROLES;
  protected readonly admins = signal<AdminUser[]>([]);
  protected readonly error = signal<string | null>(null);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
    displayName: ['', Validators.required],
    role: ['MODERATOR' as AdminRole],
    password: ['', [Validators.required, Validators.minLength(8)]],
  });

  constructor() {
    this.load();
  }

  protected roleHelp(role: AdminRole): string {
    return ROLES.find((r) => r.role === role)?.help ?? '';
  }

  protected create(): void {
    const v = this.form.getRawValue();
    this.error.set(null);
    this.api.createAdmin(v.email, v.displayName, v.role, v.password).subscribe({
      next: () => {
        this.form.reset();
        this.load();
      },
      error: (e: unknown) => this.error.set(toApiError(e).details),
    });
  }

  protected update(a: AdminUser, role: AdminRole, active: boolean): void {
    this.error.set(null);
    this.api.updateAdmin(a.id, role, active).subscribe({
      next: () => this.load(),
      error: (e: unknown) => {
        this.error.set(toApiError(e).details);
        this.load();
      },
    });
  }

  private load(): void {
    this.api.admins().subscribe({
      next: (list) => this.admins.set(list),
      error: (e: unknown) => this.error.set(toApiError(e).message),
    });
  }
}
