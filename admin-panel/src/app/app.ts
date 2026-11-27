import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AdminRole, AuthService } from './core/auth/auth.service';
import { label } from './shared/formatting';
import { Icon, IconName } from './shared/icon';

interface NavItem {
  path: string;
  label: string;
  icon: IconName;
  group: 'Moderation' | 'Manage';
  roles?: AdminRole[];
}

const NAV: NavItem[] = [
  { path: '/', label: 'Dashboard', icon: 'dashboard', group: 'Moderation' },
  { path: '/users', label: 'Users', icon: 'people', group: 'Moderation' },
  { path: '/verifications', label: 'Verifications', icon: 'verified', group: 'Moderation' },
  { path: '/reports', label: 'Reports', icon: 'flag', group: 'Moderation' },
  { path: '/flagged', label: 'Flagged', icon: 'warning', group: 'Moderation' },
  { path: '/content', label: 'Content', icon: 'article', group: 'Manage' },
  { path: '/plans', label: 'Plans', icon: 'star', group: 'Manage', roles: ['SUPER_ADMIN'] },
  { path: '/admins', label: 'Admins', icon: 'person', group: 'Manage', roles: ['SUPER_ADMIN'] },
  { path: '/audit', label: 'Audit log', icon: 'history', group: 'Manage', roles: ['SUPER_ADMIN'] },
];

/** Application shell: sidebar navigation for the admin's role when signed in, a plain top bar otherwise. */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Icon],
  templateUrl: './app.html',
  styleUrl: './app.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly label = label;

  private readonly visible = computed(() => {
    const role = this.auth.role();
    return NAV.filter((item) => !item.roles || (role !== null && item.roles.includes(role)));
  });

  /** Visible items grouped under their section heading, in order. */
  protected readonly groups = computed(() => {
    const groups: { name: string; items: NavItem[] }[] = [];
    for (const item of this.visible()) {
      const last = groups.at(-1);
      if (last?.name === item.group) last.items.push(item);
      else groups.push({ name: item.group, items: [item] });
    }
    return groups;
  });

  protected readonly initials = computed(() => {
    const name = this.auth.admin()?.displayName ?? '';
    return (
      name
        .split(/\s+/)
        .filter(Boolean)
        .slice(0, 2)
        .map((part) => part[0]!.toUpperCase())
        .join('') || 'A'
    );
  });
}
