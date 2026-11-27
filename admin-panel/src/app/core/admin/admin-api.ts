import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiClient } from '../api/api-client';
import { Page } from '../api/api.models';
import { AdminRole, AdminUser } from '../auth/auth.service';

export type UserStatus =
  'PENDING_VERIFICATION' | 'ACTIVE' | 'DEACTIVATED' | 'SUSPENDED' | 'BANNED' | 'DELETED';
export type UserAction = 'WARN' | 'SUSPEND' | 'BAN' | 'REINSTATE';
export type ReportStatus = 'OPEN' | 'IN_REVIEW' | 'RESOLVED' | 'DISMISSED';
export type VerificationStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED';
export type PhotoModeration = 'PENDING' | 'APPROVED' | 'REJECTED';

export interface Dashboard {
  stats: {
    totalUsers: number;
    activeUsers: number;
    pendingVerificationAccounts: number;
    suspendedUsers: number;
    bannedUsers: number;
    newUsersLast7Days: number;
    completeProfiles: number;
    pendingSelfieReviews: number;
    openReports: number;
    matchesLast7Days: number;
    messagesLast24Hours: number;
  };
  activeSubscriptions: number;
  signupsLast14Days: { date: string; count: number }[];
  /** Accounts matching an automatic flag rule (see {@link FlaggedAccount}). */
  flaggedAccounts: number;
}

/** An account the automatic rules flagged for a moderator to look at. Flags never act on their own. */
export interface FlaggedAccount {
  id: string;
  email?: string;
  phone?: string;
  displayName?: string;
  status: string;
  reasons: string[];
}

export interface UserSummary {
  id: string;
  email?: string;
  phone?: string;
  displayName?: string;
  status: UserStatus;
  verified: boolean;
  createdAt: string;
  lastLoginAt?: string;
  reportCount: number;
}

export interface AdminPhoto {
  id: string;
  position: number;
  primary: boolean;
  moderationStatus: PhotoModeration;
  privacy: 'PUBLIC' | 'MATCHES_ONLY';
}

export interface ModerationEntry {
  id: string;
  reportId?: string;
  action: string;
  note?: string;
  adminEmail?: string;
  createdAt: string;
}

export interface UserDetail {
  account: UserSummary;
  profile?: {
    displayName: string;
    birthDate: string;
    gender: string;
    bio?: string;
    city?: string;
    visibility: string;
  };
  photos: AdminPhoto[];
  verification: { verified: boolean; status?: VerificationStatus; rejectionReason?: string };
  moderationHistory: ModerationEntry[];
}

export interface VerificationItem {
  requestId: string;
  userId: string;
  status: VerificationStatus;
  rejectionReason?: string;
  submittedAt: string;
  reviewedAt?: string;
}

export interface Report {
  id: string;
  reporterId?: string;
  reportedUserId?: string;
  reportedName?: string;
  messageId?: string;
  reason: string;
  details?: string;
  evidenceJson?: string;
  status: ReportStatus;
  assignedAdminEmail?: string;
  createdAt: string;
  resolvedAt?: string;
}

export interface Icebreaker {
  id: string;
  text: string;
  category?: string;
  active: boolean;
}

export interface ProfilePrompt {
  id: number;
  text: string;
  category?: string;
  active: boolean;
}

export interface Interest {
  id: number;
  name: string;
  category: string;
  active: boolean;
}

export type DateCategory =
  'COFFEE' | 'FOOD' | 'OUTDOORS' | 'CULTURE' | 'ACTIVITY' | 'NIGHTLIFE' | 'OTHER';

export interface DateIdea {
  id: string;
  title: string;
  description?: string;
  category: DateCategory;
  city?: string;
  venueName?: string;
  priceLevel?: number;
  latitude?: number;
  longitude?: number;
  active: boolean;
}

export interface Plan {
  id: string;
  code: string;
  name: string;
  description?: string;
  priceMinor: number;
  currency: string;
  durationDays: number;
  entitlements: Record<string, boolean>;
  active: boolean;
  sortOrder: number;
}

export interface AuditEntry {
  id: number;
  actorType: string;
  actorEmail?: string;
  action: string;
  entityType?: string;
  entityId?: string;
  metadataJson?: string;
  ipAddress?: string;
  createdAt: string;
}

/** Every admin API call, typed. Roles are enforced by the server. */
@Injectable({ providedIn: 'root' })
export class AdminApi {
  private readonly api = inject(ApiClient);

  dashboard(): Observable<Dashboard> {
    return this.api.get('/admin/dashboard');
  }

  users(q: string, status: UserStatus | '', page: number): Observable<Page<UserSummary>> {
    return this.api.get('/admin/users', { q, status, page, size: 25 });
  }

  user(id: string): Observable<UserDetail> {
    return this.api.get(`/admin/users/${id}`);
  }

  userAction(id: string, action: UserAction, note: string): Observable<UserDetail> {
    return this.api.post(`/admin/users/${id}/actions`, { action, note });
  }

  moderatePhoto(photoId: string, status: PhotoModeration): Observable<void> {
    return this.api.post(`/admin/photos/${photoId}/moderation`, { status });
  }

  verifications(status: VerificationStatus, page: number): Observable<Page<VerificationItem>> {
    return this.api.get('/admin/verifications', { status, page, size: 25 });
  }

  decideVerification(
    requestId: string,
    approve: boolean,
    reason?: string,
  ): Observable<VerificationItem> {
    return this.api.post(`/admin/verifications/${requestId}/decision`, { approve, reason });
  }

  reports(status: ReportStatus | '', page: number): Observable<Page<Report>> {
    return this.api.get('/admin/reports', { status, page, size: 25 });
  }

  report(id: string): Observable<Report> {
    return this.api.get(`/admin/reports/${id}`);
  }

  assignReport(id: string): Observable<Report> {
    return this.api.post(`/admin/reports/${id}/assign`);
  }

  closeReport(id: string, outcome: 'RESOLVED' | 'DISMISSED', note: string): Observable<Report> {
    return this.api.post(`/admin/reports/${id}/close`, { outcome, note });
  }

  icebreakers(): Observable<Icebreaker[]> {
    return this.api.get('/admin/content/icebreakers');
  }

  saveIcebreaker(item: Omit<Icebreaker, 'id'>, id?: string): Observable<Icebreaker> {
    return id
      ? this.api.put(`/admin/content/icebreakers/${id}`, item)
      : this.api.post('/admin/content/icebreakers', item);
  }

  prompts(): Observable<ProfilePrompt[]> {
    return this.api.get('/admin/content/prompts');
  }

  savePrompt(item: Omit<ProfilePrompt, 'id'>, id?: number): Observable<ProfilePrompt> {
    return id
      ? this.api.put(`/admin/content/prompts/${id}`, item)
      : this.api.post('/admin/content/prompts', item);
  }

  flagged(): Observable<FlaggedAccount[]> {
    return this.api.get('/admin/flagged');
  }

  interests(): Observable<Interest[]> {
    return this.api.get('/admin/content/interests');
  }

  saveInterest(item: Omit<Interest, 'id'>, id?: number): Observable<Interest> {
    return id
      ? this.api.put(`/admin/content/interests/${id}`, item)
      : this.api.post('/admin/content/interests', item);
  }

  dateIdeas(): Observable<DateIdea[]> {
    return this.api.get('/admin/content/date-ideas');
  }

  saveDateIdea(item: Omit<DateIdea, 'id'>, id?: string): Observable<DateIdea> {
    return id
      ? this.api.put(`/admin/content/date-ideas/${id}`, item)
      : this.api.post('/admin/content/date-ideas', item);
  }

  plans(): Observable<Plan[]> {
    return this.api.get('/admin/plans');
  }

  savePlan(plan: Omit<Plan, 'id'>, id?: string): Observable<Plan> {
    return id ? this.api.put(`/admin/plans/${id}`, plan) : this.api.post('/admin/plans', plan);
  }

  admins(): Observable<AdminUser[]> {
    return this.api.get('/admin/admins');
  }

  createAdmin(
    email: string,
    displayName: string,
    role: AdminRole,
    password: string,
  ): Observable<AdminUser> {
    return this.api.post('/admin/admins', { email, displayName, role, password });
  }

  updateAdmin(id: string, role: AdminRole, active: boolean): Observable<AdminUser> {
    return this.api.put(`/admin/admins/${id}`, { role, active });
  }

  audit(action: string, page: number): Observable<Page<AuditEntry>> {
    return this.api.get('/admin/audit', { action, page, size: 50 });
  }
}
