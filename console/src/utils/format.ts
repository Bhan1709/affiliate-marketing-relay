import type { PayoutType } from '../api/types';

const DASH = '—';

export function formatMoney(value: number | null | undefined, currency = 'USD'): string {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return DASH;
  const amount = Number(value);
  try {
    return new Intl.NumberFormat('en-US', { style: 'currency', currency }).format(amount);
  } catch {
    return `${amount.toFixed(2)} ${currency}`;
  }
}

export function formatNumber(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return DASH;
  return new Intl.NumberFormat('en-US').format(Number(value));
}

/** 0.3333 -> "33.3%"; null means there was nothing to divide by. */
export function formatEfficacy(value: number | null | undefined): string {
  if (value === null || value === undefined) return DASH;
  return `${(Number(value) * 100).toFixed(1)}%`;
}

/** 0.3333 -> 33.3, clamped to 0..100 for CSS bar widths. */
export function percentWidth(value: number | null | undefined): number {
  if (value === null || value === undefined) return 0;
  return Math.max(0, Math.min(100, Number(value) * 100));
}

export function formatPayout(
  payoutType: PayoutType,
  value: number | null | undefined,
  currency = 'USD'
): string {
  if (value === null || value === undefined) return DASH;
  if (payoutType === 'PERCENT') return `${Number(value).toLocaleString('en-US')}%`;
  return formatMoney(value, currency);
}

export function formatDateTime(value: string | null | undefined): string {
  if (!value) return DASH;
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString();
}

export function formatDate(value: string | null | undefined): string {
  if (!value) return DASH;
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleDateString();
}

const pad = (value: number) => String(value).padStart(2, '0');

/** Date -> value for an <input type="datetime-local"> in the browser's timezone. */
export function toDateTimeLocal(value: Date = new Date()): string {
  return `${value.getFullYear()}-${pad(value.getMonth() + 1)}-${pad(value.getDate())}T${pad(value.getHours())}:${pad(value.getMinutes())}`;
}

/** <input type="datetime-local"> value -> ISO-8601 UTC, or null when empty/invalid. */
export function fromDateTimeLocal(value: string | null | undefined): string | null {
  if (!value) return null;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date.toISOString();
}

/** "a sentence" -> "A sentence" for building client-side messages. */
export function capitalise(value: string): string {
  return value.charAt(0).toUpperCase() + value.slice(1);
}
