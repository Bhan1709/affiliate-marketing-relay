export type CreditPolicy = 'LAST_CLICK' | 'FIRST_CLICK' | 'LAST_TO_CART';

export interface AttributionWinner {
  clickId: string;
  partnerId: number;
}

export interface RejectedClick {
  clickId: string;
  partnerId: number;
  reason: string;
}

/** The shape stored in attribution.reason_json by the backend. */
export interface AttributionReason {
  policy: CreditPolicy;
  windowDays: number;
  candidateCount: number;
  winner?: AttributionWinner | null;
  rejected: RejectedClick[];
  rejectionReason?: string | null;
}
