import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { signInAs } from './testing';

describe('App shell', () => {
  afterEach(() => sessionStorage.clear());

  function render() {
    TestBed.configureTestingModule({ imports: [App], providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows no navigation while signed out', () => {
    const el = render();
    expect(el.querySelector('.topbar__title')?.textContent).toContain('Admin Panel');
    expect(el.querySelector('nav')).toBeNull();
    expect(el.querySelector('router-outlet')).not.toBeNull();
  });

  it('hides super-admin pages from moderators', () => {
    signInAs('MODERATOR');
    const links = Array.from(render().querySelectorAll('nav a')).map((a) => a.textContent?.trim());
    expect(links).toContain('Reports');
    expect(links).toContain('Verifications');
    expect(links).not.toContain('Plans');
    expect(links).not.toContain('Admins');
    expect(links).not.toContain('Audit log');
  });

  it('shows every page to super admins', () => {
    signInAs('SUPER_ADMIN');
    const links = Array.from(render().querySelectorAll('nav a')).map((a) => a.textContent?.trim());
    expect(links).toEqual([
      'Dashboard',
      'Users',
      'Verifications',
      'Reports',
      'Flagged',
      'Content',
      'Plans',
      'Admins',
      'Audit log',
    ]);
  });
});
