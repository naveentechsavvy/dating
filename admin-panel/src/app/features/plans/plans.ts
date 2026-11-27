import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { AdminApi, Plan } from '../../core/admin/admin-api';
import { toApiError } from '../../core/api/api-client';
import { price } from '../../shared/formatting';

/**
 * Premium plans. Admins type prices in rupees (100 = ₹100). The API stores the smallest
 * currency unit (paise), which is what Razorpay expects, so the form converts both ways.
 */
@Component({
  selector: 'app-plans',
  imports: [ReactiveFormsModule],
  template: `
    <section class="page">
      <header class="page__header">
        <div>
          <h1>Premium plans</h1>
          <p class="muted small">
            Subscriptions start only after the payment provider confirms payment.
          </p>
        </div>
      </header>
      @if (error(); as message) {
        <p class="alert" role="alert">{{ message }}</p>
      }
      <form class="card form" [formGroup]="form" (ngSubmit)="save()">
        <h2>{{ editing() ? 'Edit plan' : 'New plan' }}</h2>
        <div class="grid">
          <label class="field"
            ><span>Code</span><input class="input" formControlName="code" placeholder="PREMIUM_1M"
          /></label>
          <label class="field"
            ><span>Name</span><input class="input" formControlName="name"
          /></label>
          <label class="field"
            ><span>Price ({{ form.controls.currency.value || 'INR' }})</span>
            <input
              class="input"
              type="number"
              min="0"
              step="0.01"
              formControlName="price"
              placeholder="100"
          /></label>
          <label class="field"
            ><span>Currency</span><input class="input" formControlName="currency" maxlength="3"
          /></label>
          <label class="field"
            ><span>Duration (days)</span>
            <input class="input" type="number" min="1" formControlName="durationDays"
          /></label>
          <label class="field"
            ><span>Sort order</span><input class="input" type="number" formControlName="sortOrder"
          /></label>
        </div>
        <label class="field"
          ><span>Description</span><input class="input" formControlName="description"
        /></label>
        <div class="toolbar">
          <label class="checkbox"
            ><input type="checkbox" formControlName="unlimitedLikes" /> Unlimited likes</label
          >
          <label class="checkbox"
            ><input type="checkbox" formControlName="seeWhoLikesYou" /> See who likes you</label
          >
          <label class="checkbox"
            ><input type="checkbox" formControlName="undo" /> Undo last pass</label
          >
          <label class="checkbox"
            ><input type="checkbox" formControlName="boost" /> Daily Boost</label
          >
          <label class="checkbox"><input type="checkbox" formControlName="active" /> On sale</label>
        </div>
        <div class="toolbar">
          <button class="btn" type="submit" [disabled]="form.invalid">Save</button>
          @if (editing()) {
            <button class="btn btn--secondary" type="button" (click)="reset()">Cancel</button>
          }
        </div>
      </form>
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr>
              <th>Plan</th>
              <th>Price</th>
              <th>Days</th>
              <th>Status</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            @for (p of plans(); track p.id) {
              <tr>
                <td>
                  {{ p.name }} <span class="muted small">· {{ p.code }}</span>
                </td>
                <td>{{ price(p.priceMinor, p.currency) }}</td>
                <td>{{ p.durationDays }}</td>
                <td>{{ p.active ? 'On sale' : 'Hidden' }}</td>
                <td><button class="link-button" (click)="edit(p)">Edit</button></td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    </section>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PlansPage {
  private readonly api = inject(AdminApi);
  protected readonly price = price;
  protected readonly plans = signal<Plan[]>([]);
  protected readonly editing = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    code: ['', [Validators.required, Validators.pattern(/^[A-Z0-9_]{2,50}$/)]],
    name: ['', Validators.required],
    description: [''],
    // Entered in whole currency units (₹100). Up to two decimals. Stored by the API in paise.
    price: [0, [Validators.required, Validators.min(0), Validators.pattern(/^\d+(\.\d{1,2})?$/)]],
    currency: ['INR', [Validators.required, Validators.pattern(/^[A-Z]{3}$/)]],
    durationDays: [30, [Validators.required, Validators.min(1)]],
    sortOrder: [0],
    unlimitedLikes: [true],
    seeWhoLikesYou: [true],
    undo: [true],
    boost: [true],
    active: [true],
  });

  constructor() {
    this.load();
  }

  protected edit(p: Plan): void {
    this.editing.set(p.id);
    this.form.setValue({
      code: p.code,
      name: p.name,
      description: p.description ?? '',
      price: p.priceMinor / 100,
      currency: p.currency,
      durationDays: p.durationDays,
      sortOrder: p.sortOrder,
      unlimitedLikes: !!p.entitlements['unlimitedLikes'],
      seeWhoLikesYou: !!p.entitlements['seeWhoLikesYou'],
      undo: !!p.entitlements['undo'],
      boost: !!p.entitlements['boost'],
      active: p.active,
    });
  }

  protected reset(): void {
    this.editing.set(null);
    this.form.reset();
  }

  protected save(): void {
    const v = this.form.getRawValue();
    const plan: Omit<Plan, 'id'> = {
      code: v.code,
      name: v.name,
      description: v.description,
      priceMinor: Math.round(v.price * 100),
      currency: v.currency,
      durationDays: v.durationDays,
      sortOrder: v.sortOrder,
      active: v.active,
      entitlements: {
        unlimitedLikes: v.unlimitedLikes,
        seeWhoLikesYou: v.seeWhoLikesYou,
        undo: v.undo,
        boost: v.boost,
      },
    };
    this.error.set(null);
    this.api.savePlan(plan, this.editing() ?? undefined).subscribe({
      next: () => {
        this.reset();
        this.load();
      },
      error: (e: unknown) => this.error.set(toApiError(e).details),
    });
  }

  private load(): void {
    this.api.plans().subscribe({
      next: (p) => this.plans.set(p),
      error: (e: unknown) => this.error.set(toApiError(e).message),
    });
  }
}
