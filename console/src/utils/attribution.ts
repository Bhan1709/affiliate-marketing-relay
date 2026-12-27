import type { CreditPolicy } from '../types/attribution';
import type { ConversionStatus } from '../api/types';

export const policyLabels: Record<CreditPolicy, string> = {
  LAST_CLICK: 'Last click',
  FIRST_CLICK: 'First click',
  LAST_TO_CART: 'Last to cart'
};

export const reasonLabels: Record<string, string> = {
  NO_ELIGIBLE_CLICK: 'No eligible click was found for this sale.',
  WRONG_PROGRAM: 'This click belongs to another program.',
  DIFFERENT_VISITOR: 'This click belongs to a different visitor.',
  BOT_CLICK: 'This click was flagged as a bot.',
  PARTNER_NOT_ACTIVE: 'The partner is no longer active.',
  CLICK_AFTER_CONVERSION: 'The click happened after the sale.',
  OUTSIDE_REFERRAL_WINDOW: 'The click is outside the referral window.',
  NO_CART_EVENT: 'There was no add-to-cart event tied to this click.',
  SUPERSEDED_BY_LATER_CLICK: 'Superseded by a later click.',
  SUPERSEDED_BY_EARLIER_CLICK: 'Superseded by an earlier click.',
  SUPERSEDED_BY_LATER_CART: 'Superseded by a later add-to-cart event.'
};

/** Turns a machine reason code into a sentence a person can read. */
export function readableReason(code: string): string {
  if (reasonLabels[code]) return reasonLabels[code];
  return (
    code
      .toLowerCase()
      .split('_')
      .filter(Boolean)
      .join(' ')
      .replace(/^./, (letter) => letter.toUpperCase()) + '.'
  );
}

export const statusLabels: Record<ConversionStatus, string> = {
  PENDING: 'Pending',
  ATTRIBUTED: 'Attributed',
  REJECTED: 'Rejected',
  REVERSED: 'Reversed'
};

export const eventKindLabels: Record<string, string> = {
  SALE: 'Sale',
  LEAD: 'Lead',
  SIGNUP: 'Signup',
  CART: 'Cart'
};
