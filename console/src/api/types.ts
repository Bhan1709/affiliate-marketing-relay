import type { AttributionReason, CreditPolicy } from '../types/attribution';

export type Role = 'admin' | 'viewer';
export type PayoutType = 'FLAT' | 'PERCENT';
export type EventKind = 'SALE' | 'LEAD' | 'SIGNUP' | 'CART';
export type PartnerStatus = 'ACTIVE' | 'PAUSED' | 'DECLINED';
export type ConversionStatus = 'PENDING' | 'ATTRIBUTED' | 'REJECTED' | 'REVERSED';

export interface User {
  id: number;
  email: string;
  displayName: string;
  role: Role;
}

export interface LoginResponse {
  token: string;
  expiresAt: string;
  user: User;
}

export interface StreamTokenResponse {
  token: string;
  expiresAt: string;
  expiresInSeconds: number;
}

export interface Program {
  id: number;
  name: string;
  slug: string;
  trackingDomain: string;
  siteDomain: string;
  referralWindowDays: number;
  defaultCreditPolicy: CreditPolicy;
  currencyCode: string;
}

export interface ProgramInput {
  name: string;
  slug: string;
  trackingDomain: string;
  siteDomain: string;
  referralWindowDays: number;
  defaultCreditPolicy: CreditPolicy;
  currencyCode: string;
}

export type ProgramUpdateInput = Omit<ProgramInput, 'slug' | 'currencyCode'>;

export interface Partner {
  id: number;
  programId: number;
  name: string;
  slug: string;
  status: PartnerStatus;
}

export interface PartnerInput {
  programId: number;
  name: string;
  status?: PartnerStatus;
}

export interface PartnerUpdateInput {
  name: string;
  status: PartnerStatus;
}

export interface EventType {
  id: number;
  programId: number;
  name: string;
  kind: EventKind;
  defaultPayout: number;
  payoutType: PayoutType;
  payoutCurrency: string;
}

export interface EventTypeInput {
  programId: number;
  name: string;
  kind: EventKind;
  defaultPayout: number;
  payoutType: PayoutType;
}

export type EventTypeUpdateInput = Omit<EventTypeInput, 'programId'>;

export interface TrackingLink {
  id: number;
  programId: number;
  partnerId: number;
  partnerName: string;
  eventTypeId: number;
  eventTypeName: string;
  token: string;
  destinationUrl: string;
  campaign: string | null;
  priority: number;
  active: boolean;
  url: string;
  tagSnippet: string;
  createdAt: string;
}

export interface LinkInput {
  programId: number;
  partnerId: number;
  eventTypeId: number;
  destinationUrl: string;
  campaign?: string;
  priority?: number;
}

export interface ConversionSummary {
  id: number;
  orderRef: string;
  eventTypeId: number;
  eventTypeName: string;
  eventTypeKind: EventKind;
  amount: number;
  currency: string;
  status: ConversionStatus;
  rejectionReason: string | null;
  source: 'TAG' | 'SERVER';
  clickId: string | null;
  occurredAt: string;
  receivedAt: string;
  partnerId: number | null;
  partnerName: string | null;
  commissionAmount: number | null;
  commissionCurrency: string | null;
}

export interface ConversionsPage {
  items: ConversionSummary[];
  page: number;
  pageSize: number;
  total: number;
  totalPages: number;
}

export interface AttributionDetail {
  id: number;
  clickId: string;
  partnerId: number;
  partnerName: string;
  policy: CreditPolicy;
  referralWindowDays: number;
  payoutType: PayoutType;
  payoutValue: number;
  commissionAmount: number;
  commissionCurrency: string;
  decidedAt: string;
  reason: AttributionReason;
}

export interface ConversionItem {
  sku: string;
  quantity: number;
  price: number;
}

export interface LedgerEntry {
  id: number;
  kind: 'CREDIT' | 'REVERSAL';
  amount: number;
  currency: string;
  occurredAt: string;
  createdAt: string;
}

export interface OutboxNote {
  id: number;
  eventType: string;
  status: 'NEW' | 'DONE' | 'FAILED';
  attempts: number;
  nextAttemptAt: string | null;
  processedAt: string | null;
  createdAt: string;
  lastError: string | null;
}

export interface ConversionDetail {
  id: number;
  programId: number;
  program: string;
  programName: string;
  eventTypeId: number;
  eventTypeName: string;
  eventTypeKind: EventKind;
  orderRef: string;
  amount: number;
  currency: string;
  status: ConversionStatus;
  rejectionReason: string | null;
  source: 'TAG' | 'SERVER';
  clickId: string | null;
  occurredAt: string;
  receivedAt: string;
  attribution: AttributionDetail | null;
  items: ConversionItem[];
  ledger: LedgerEntry[];
  outbox: OutboxNote[];
}

export interface EfficacyDay {
  date: string;
  initiated: number;
  attributable: number;
  efficacy: number | null;
  conversions: number;
  attributedConversions: number;
  attributedSalesAmount: number;
}

export interface EfficacyTotals {
  initiated: number;
  attributable: number;
  efficacy: number | null;
  conversions: number;
  attributedConversions: number;
  attributedSalesAmount: number;
}

export interface EfficacyReport {
  program: string;
  currency: string;
  from: string;
  to: string;
  days: EfficacyDay[];
  totals: EfficacyTotals;
}

export interface PartnerSummary {
  id: number;
  name: string;
  slug: string;
  status: PartnerStatus;
  clicks: number;
  attributedConversions: number;
  attributedSalesAmount: number;
  credited: number;
  reversed: number;
  netOwed: number;
}

export interface PartnerLeaderboard {
  program: string;
  currency: string;
  partners: PartnerSummary[];
  totalNetOwed: number;
}

export interface FailedOutboxNote {
  id: number;
  eventType: string;
  aggregateId: number;
  status: 'FAILED';
  attempts: number;
  nextAttemptAt: string | null;
  createdAt: string;
  processedAt: string | null;
  lastError: string | null;
  programId: number | null;
  orderRef: string | null;
}

export interface SimulationClick {
  clickId: string;
  partnerId: number;
  priority?: number;
  visitorId?: string;
  clickedAt: string;
  bot?: boolean;
  partnerActive?: boolean;
}

export interface SimulationCartTouch {
  clickId: string;
  occurredAt: string;
}

export interface SimulationRequest {
  program: string;
  eventType: string;
  policy?: CreditPolicy;
  windowDays?: number;
  amount: number;
  occurredAt: string;
  clickId?: string;
  visitorId?: string;
  payoutType?: PayoutType;
  payoutValue?: number;
  clicks?: SimulationClick[];
  cartTouches?: SimulationCartTouch[];
}

export interface SimulationResponse {
  attributed: boolean;
  rejectionReason: string | null;
  policy: CreditPolicy;
  windowDays: number;
  winner: { clickId: string; partnerId: number } | null;
  payoutType: PayoutType;
  payoutValue: number;
  commissionAmount: number;
  reason: AttributionReason;
  partnerNames: Record<string, string>;
}

export interface LiveEvent<T = Record<string, unknown>> {
  type: string;
  at: string;
  programId: number;
  data: T;
}
