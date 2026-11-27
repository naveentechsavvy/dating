import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { DomSanitizer, SafeUrl } from '@angular/platform-browser';
import { Subscription } from 'rxjs';
import { ApiClient } from '../core/api/api-client';

/**
 * An image from the API (user photos, selfies). They are private, so a plain <img src> would have no token;
 * the bytes are fetched with the admin token and shown through an object URL that is released afterwards.
 */
@Component({
  selector: 'app-secure-image',
  template: `
    @if (url(); as src) {
      <img [src]="src" [alt]="alt()" />
    } @else if (failed()) {
      <span class="secure-image__placeholder">Couldn't load image</span>
    } @else {
      <span class="secure-image__placeholder">Loading…</span>
    }
  `,
  styles: `
    :host { display: block; background: var(--color-background); border-radius: var(--radius-md); overflow: hidden; }
    img { display: block; width: 100%; height: 100%; object-fit: cover; }
    .secure-image__placeholder { display: grid; place-items: center; height: 100%; min-height: 120px;
      color: var(--color-ink-muted); font-size: 0.85rem; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SecureImage {
  private readonly api = inject(ApiClient);
  private readonly sanitizer = inject(DomSanitizer);

  /** API path such as /admin/photos/{id}. */
  readonly path = input.required<string>();
  readonly alt = input('');

  protected readonly url = signal<SafeUrl | null>(null);
  protected readonly failed = signal(false);
  private objectUrl: string | null = null;
  private sub?: Subscription;

  constructor() {
    effect(() => {
      const path = this.path();
      this.release();
      this.failed.set(false);
      this.sub = this.api.getBlob(path).subscribe({
        next: (blob) => {
          this.objectUrl = URL.createObjectURL(blob);
          this.url.set(this.sanitizer.bypassSecurityTrustUrl(this.objectUrl));
        },
        error: () => this.failed.set(true),
      });
    });
    inject(DestroyRef).onDestroy(() => this.release());
  }

  private release(): void {
    this.sub?.unsubscribe();
    if (this.objectUrl) {
      URL.revokeObjectURL(this.objectUrl);
      this.objectUrl = null;
    }
    this.url.set(null);
  }
}
