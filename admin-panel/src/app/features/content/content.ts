import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import {
  AdminApi,
  DateCategory,
  DateIdea,
  Icebreaker,
  Interest,
  ProfilePrompt,
} from '../../core/admin/admin-api';
import { toApiError } from '../../core/api/api-client';
import { AuthService } from '../../core/auth/auth.service';
import { label } from '../../shared/formatting';

type Tab = 'icebreakers' | 'prompts' | 'interests' | 'dates';

const CATEGORIES: DateCategory[] = [
  'COFFEE',
  'FOOD',
  'OUTDOORS',
  'CULTURE',
  'ACTIVITY',
  'NIGHTLIFE',
  'OTHER',
];

/** Icebreaker questions, profile prompts, the interest catalog and date ideas (public venues). Moderators can edit. */
@Component({
  selector: 'app-content',
  imports: [ReactiveFormsModule],
  template: `
    <section class="page">
      <header class="page__header"><h1>Content</h1></header>
      <div class="toolbar" role="tablist">
        @for (t of tabs; track t.id) {
          <button
            role="tab"
            class="btn btn--small"
            [class.btn--secondary]="tab() !== t.id"
            [attr.aria-selected]="tab() === t.id"
            (click)="tab.set(t.id)"
          >
            {{ t.label }}
          </button>
        }
      </div>
      @if (error(); as message) {
        <p class="alert" role="alert">{{ message }}</p>
      }

      @switch (tab()) {
        @case ('icebreakers') {
          @if (auth.canModerate()) {
            <form class="card form" [formGroup]="iceForm" (ngSubmit)="saveIcebreaker()">
              <h2>{{ editingIce() ? 'Edit question' : 'New question' }}</h2>
              <label class="field"
                ><span>Question</span> <input class="input" formControlName="text" maxlength="300"
              /></label>
              <label class="field"
                ><span>Category</span>
                <input class="input" formControlName="category" maxlength="50"
              /></label>
              <label class="checkbox"
                ><input type="checkbox" formControlName="active" /> Suggested in chats</label
              >
              <div class="toolbar">
                <button class="btn" type="submit" [disabled]="iceForm.invalid">Save</button>
                @if (editingIce()) {
                  <button class="btn btn--secondary" type="button" (click)="resetIce()">
                    Cancel
                  </button>
                }
              </div>
            </form>
          }
          <div class="table-wrap">
            <table class="table">
              <thead>
                <tr>
                  <th>Question</th>
                  <th>Category</th>
                  <th>Status</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                @for (q of icebreakers(); track q.id) {
                  <tr>
                    <td>{{ q.text }}</td>
                    <td>{{ q.category }}</td>
                    <td>{{ q.active ? 'Active' : 'Hidden' }}</td>
                    <td>
                      @if (auth.canModerate()) {
                        <button class="link-button" (click)="editIce(q)">Edit</button>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
        @case ('prompts') {
          @if (auth.canModerate()) {
            <form class="card form" [formGroup]="promptForm" (ngSubmit)="savePrompt()">
              <h2>{{ editingPrompt() ? 'Edit prompt' : 'New prompt' }}</h2>
              <p class="muted small">
                People answer up to 3 prompts on their profile, e.g. "My perfect Sunday is…".
              </p>
              <div class="grid">
                <label class="field"
                  ><span>Prompt</span> <input class="input" formControlName="text" maxlength="150"
                /></label>
                <label class="field"
                  ><span>Category</span>
                  <input class="input" formControlName="category" maxlength="50"
                /></label>
              </div>
              <label class="checkbox"
                ><input type="checkbox" formControlName="active" /> People can choose it</label
              >
              <div class="toolbar">
                <button class="btn" type="submit" [disabled]="promptForm.invalid">Save</button>
                @if (editingPrompt()) {
                  <button class="btn btn--secondary" type="button" (click)="resetPrompt()">
                    Cancel
                  </button>
                }
              </div>
            </form>
          }
          <div class="table-wrap">
            <table class="table">
              <thead>
                <tr>
                  <th>Prompt</th>
                  <th>Category</th>
                  <th>Status</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                @for (p of prompts(); track p.id) {
                  <tr>
                    <td>{{ p.text }}</td>
                    <td>{{ p.category }}</td>
                    <td>{{ p.active ? 'Active' : 'Hidden' }}</td>
                    <td>
                      @if (auth.canModerate()) {
                        <button class="link-button" (click)="editPrompt(p)">Edit</button>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
        @case ('interests') {
          @if (auth.canModerate()) {
            <form class="card form" [formGroup]="interestForm" (ngSubmit)="saveInterest()">
              <h2>{{ editingInterest() ? 'Edit interest' : 'New interest' }}</h2>
              <div class="grid">
                <label class="field"
                  ><span>Name</span><input class="input" formControlName="name" maxlength="50"
                /></label>
                <label class="field"
                  ><span>Category</span>
                  <input class="input" formControlName="category" maxlength="50"
                /></label>
              </div>
              <label class="checkbox"
                ><input type="checkbox" formControlName="active" /> Shown in the picker</label
              >
              <div class="toolbar">
                <button class="btn" type="submit" [disabled]="interestForm.invalid">Save</button>
                @if (editingInterest()) {
                  <button class="btn btn--secondary" type="button" (click)="resetInterest()">
                    Cancel
                  </button>
                }
              </div>
            </form>
          }
          <div class="table-wrap">
            <table class="table">
              <thead>
                <tr>
                  <th>Interest</th>
                  <th>Category</th>
                  <th>Status</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                @for (i of interests(); track i.id) {
                  <tr>
                    <td>{{ i.name }}</td>
                    <td>{{ i.category }}</td>
                    <td>{{ i.active ? 'Active' : 'Hidden' }}</td>
                    <td>
                      @if (auth.canModerate()) {
                        <button class="link-button" (click)="editInterest(i)">Edit</button>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
        @case ('dates') {
          @if (auth.canModerate()) {
            <form class="card form" [formGroup]="dateForm" (ngSubmit)="saveDateIdea()">
              <h2>{{ editingDate() ? 'Edit date idea' : 'New date idea' }}</h2>
              <p class="muted small">
                Public places only. Ideas are suggested to people in the same city or within 25 km.
              </p>
              <div class="grid">
                <label class="field"
                  ><span>Title</span><input class="input" formControlName="title" maxlength="150"
                /></label>
                <label class="field"
                  ><span>Category</span>
                  <select class="input" formControlName="category">
                    @for (c of categories; track c) {
                      <option [value]="c">{{ label(c) }}</option>
                    }
                  </select></label
                >
                <label class="field"
                  ><span>City</span><input class="input" formControlName="city" maxlength="100"
                /></label>
                <label class="field"
                  ><span>Venue</span
                  ><input class="input" formControlName="venueName" maxlength="150"
                /></label>
                <label class="field"
                  ><span>Price level (1–4)</span>
                  <input class="input" type="number" min="1" max="4" formControlName="priceLevel"
                /></label>
                <label class="field"
                  ><span>Latitude (optional)</span>
                  <input class="input" type="number" step="any" formControlName="latitude"
                /></label>
                <label class="field"
                  ><span>Longitude (optional)</span>
                  <input class="input" type="number" step="any" formControlName="longitude"
                /></label>
              </div>
              <label class="field"
                ><span>Description</span>
                <textarea
                  class="input"
                  rows="2"
                  formControlName="description"
                  maxlength="1000"
                ></textarea>
              </label>
              <label class="checkbox"
                ><input type="checkbox" formControlName="active" /> Suggested to users</label
              >
              <div class="toolbar">
                <button class="btn" type="submit" [disabled]="dateForm.invalid">Save</button>
                @if (editingDate()) {
                  <button class="btn btn--secondary" type="button" (click)="resetDate()">
                    Cancel
                  </button>
                }
              </div>
            </form>
          }
          <div class="table-wrap">
            <table class="table">
              <thead>
                <tr>
                  <th>Idea</th>
                  <th>Where</th>
                  <th>Status</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                @for (d of dateIdeas(); track d.id) {
                  <tr>
                    <td>
                      {{ d.title }} <span class="muted small">· {{ label(d.category) }}</span>
                    </td>
                    <td>{{ d.venueName }} {{ d.city }}</td>
                    <td>{{ d.active ? 'Active' : 'Hidden' }}</td>
                    <td>
                      @if (auth.canModerate()) {
                        <button class="link-button" (click)="editDate(d)">Edit</button>
                      }
                    </td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="4" class="empty">No date ideas yet.</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
      }
    </section>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ContentPage {
  private readonly api = inject(AdminApi);
  private readonly fb = inject(FormBuilder).nonNullable;
  protected readonly auth = inject(AuthService);
  protected readonly label = label;
  protected readonly categories = CATEGORIES;
  protected readonly tabs: { id: Tab; label: string }[] = [
    { id: 'icebreakers', label: 'Icebreakers' },
    { id: 'prompts', label: 'Prompts' },
    { id: 'interests', label: 'Interests' },
    { id: 'dates', label: 'Date ideas' },
  ];

  protected readonly tab = signal<Tab>('icebreakers');
  protected readonly error = signal<string | null>(null);
  protected readonly icebreakers = signal<Icebreaker[]>([]);
  protected readonly prompts = signal<ProfilePrompt[]>([]);
  protected readonly interests = signal<Interest[]>([]);
  protected readonly dateIdeas = signal<DateIdea[]>([]);
  protected readonly editingIce = signal<string | null>(null);
  protected readonly editingPrompt = signal<number | null>(null);
  protected readonly editingInterest = signal<number | null>(null);
  protected readonly editingDate = signal<string | null>(null);

  protected readonly iceForm = this.fb.group({
    text: ['', [Validators.required, Validators.maxLength(300)]],
    category: [''],
    active: [true],
  });
  protected readonly promptForm = this.fb.group({
    text: ['', [Validators.required, Validators.maxLength(150)]],
    category: [''],
    active: [true],
  });
  protected readonly interestForm = this.fb.group({
    name: ['', Validators.required],
    category: ['', Validators.required],
    active: [true],
  });
  protected readonly dateForm = this.fb.group({
    title: ['', Validators.required],
    category: ['COFFEE' as DateCategory],
    city: [''],
    venueName: [''],
    priceLevel: [null as number | null, [Validators.min(1), Validators.max(4)]],
    latitude: [null as number | null],
    longitude: [null as number | null],
    description: [''],
    active: [true],
  });

  constructor() {
    this.reload();
  }

  protected editIce(q: Icebreaker): void {
    this.editingIce.set(q.id);
    this.iceForm.setValue({ text: q.text, category: q.category ?? '', active: q.active });
  }

  protected resetIce(): void {
    this.editingIce.set(null);
    this.iceForm.reset();
  }

  protected saveIcebreaker(): void {
    this.save(
      this.api.saveIcebreaker(this.iceForm.getRawValue(), this.editingIce() ?? undefined),
      () => this.resetIce(),
    );
  }

  protected editPrompt(p: ProfilePrompt): void {
    this.editingPrompt.set(p.id);
    this.promptForm.setValue({ text: p.text, category: p.category ?? '', active: p.active });
  }

  protected resetPrompt(): void {
    this.editingPrompt.set(null);
    this.promptForm.reset();
  }

  protected savePrompt(): void {
    this.save(
      this.api.savePrompt(this.promptForm.getRawValue(), this.editingPrompt() ?? undefined),
      () => this.resetPrompt(),
    );
  }

  protected editInterest(i: Interest): void {
    this.editingInterest.set(i.id);
    this.interestForm.setValue({ name: i.name, category: i.category, active: i.active });
  }

  protected resetInterest(): void {
    this.editingInterest.set(null);
    this.interestForm.reset();
  }

  protected saveInterest(): void {
    this.save(
      this.api.saveInterest(this.interestForm.getRawValue(), this.editingInterest() ?? undefined),
      () => this.resetInterest(),
    );
  }

  protected editDate(d: DateIdea): void {
    this.editingDate.set(d.id);
    this.dateForm.setValue({
      title: d.title,
      category: d.category,
      city: d.city ?? '',
      venueName: d.venueName ?? '',
      priceLevel: d.priceLevel ?? null,
      latitude: d.latitude ?? null,
      longitude: d.longitude ?? null,
      description: d.description ?? '',
      active: d.active,
    });
  }

  protected resetDate(): void {
    this.editingDate.set(null);
    this.dateForm.reset();
  }

  protected saveDateIdea(): void {
    const v = this.dateForm.getRawValue();
    const idea: Omit<DateIdea, 'id'> = {
      ...v,
      priceLevel: v.priceLevel ?? undefined,
      latitude: v.latitude ?? undefined,
      longitude: v.longitude ?? undefined,
    };
    this.save(this.api.saveDateIdea(idea, this.editingDate() ?? undefined), () => this.resetDate());
  }

  private save(request: import('rxjs').Observable<unknown>, done: () => void): void {
    this.error.set(null);
    request.subscribe({
      next: () => {
        done();
        this.reload();
      },
      error: (e: unknown) => this.error.set(toApiError(e).details),
    });
  }

  private reload(): void {
    const fail = (e: unknown) => this.error.set(toApiError(e).message);
    this.api.icebreakers().subscribe({ next: (v) => this.icebreakers.set(v), error: fail });
    this.api.prompts().subscribe({ next: (v) => this.prompts.set(v), error: fail });
    this.api.interests().subscribe({ next: (v) => this.interests.set(v), error: fail });
    this.api.dateIdeas().subscribe({ next: (v) => this.dateIdeas.set(v), error: fail });
  }
}
