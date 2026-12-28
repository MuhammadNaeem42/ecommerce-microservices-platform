/** Words for return reasons and states, shared by the customer's order page and the admin panel. */

export const RETURN_REASONS = {
  DOES_NOT_FIT: "Doesn't fit",
  NOT_AS_DESCRIBED: 'Not as described',
  DAMAGED: 'Arrived damaged',
  WRONG_ITEM: 'Wrong item sent',
  CHANGED_MIND: 'Changed my mind',
  OTHER: 'Something else',
};

// customer: what it means for them; admin: what is left to do
const STATUS = {
  REQUESTED: { customer: 'Waiting for the store', admin: 'New request', color: 'warning' },
  APPROVED: { customer: 'Approved: send the items back', admin: 'Approved, items on the way', color: 'info' },
  REJECTED: { customer: 'Not accepted', admin: 'Rejected', color: 'default' },
  REFUNDING: { customer: 'Refund in progress', admin: 'Refunding', color: 'info' },
  REFUNDED: { customer: 'Refunded', admin: 'Refunded', color: 'success' },
  WITHDRAWN: { customer: 'Withdrawn', admin: 'Withdrawn by customer', color: 'default' },
};

export const RETURN_STATUSES = Object.keys(STATUS);
export const returnStatus = (s) => STATUS[s] ?? { customer: s, admin: s, color: 'default' };
export const reasonLabel = (r) => RETURN_REASONS[r] ?? r;
/** The customer can take the request back until the store has refunded it. */
export const canWithdraw = (r) => r.status === 'REQUESTED' || r.status === 'APPROVED';

export const itemLine = (i) => `${i.quantity} × ${i.productName}${i.option ? ` (${i.option})` : ''}`;
