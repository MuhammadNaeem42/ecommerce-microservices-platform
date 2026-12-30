import { shortDate } from './format';

/** Groups of ledger entries a list can be narrowed to. */
export const ENTRY_FILTERS = [
  { key: 'ALL', label: 'All', types: '' },
  { key: 'SALES', label: 'Sales', types: 'SALE,DELIVERY' },
  { key: 'COMMISSION', label: 'Commission', types: 'COMMISSION,COMMISSION_REFUND' },
  { key: 'CASH', label: 'Cash collected', types: 'CASH_COLLECTED' },
  { key: 'REFUNDS', label: 'Refunds', types: 'REFUND' },
  { key: 'PAYOUTS', label: 'Payouts', types: 'PAYOUT,PAYOUT_RETURNED' },
  { key: 'ADJUSTMENTS', label: 'Adjustments', types: 'ADJUSTMENT' },
];

const PAYOUT = {
  REQUESTED: { label: 'Waiting', color: 'warning' },
  PAID: { label: 'Paid', color: 'success' },
  REJECTED: { label: 'Rejected', color: 'error' },
  CANCELLED: { label: 'Cancelled', color: 'default' },
};

export const payoutStatus = (status) => PAYOUT[status] ?? { label: status, color: 'default' };

/** Whether an entry counts towards what can be paid out yet, in words. */
export function entryState(entry) {
  if (entry.available) return 'Available';
  if (entry.held) return 'Kept back: a return is open';
  return entry.availableOn ? `On hold until ${shortDate(entry.availableOn)}` : 'On hold';
}

/** This month as 2026-12 (the statement's default). */
export const thisMonth = () => new Date().toISOString().slice(0, 7);

/** "December 2026". */
export function monthLabel(month) {
  const [year, m] = month.split('-').map(Number);
  return new Intl.DateTimeFormat('en-US', { month: 'long', year: 'numeric', timeZone: 'UTC' }).format(new Date(Date.UTC(year, m - 1, 1)));
}

/** A rate as "12.5%". */
export const percent = (rate) => (rate == null ? '–' : `${Number(rate)}%`);
