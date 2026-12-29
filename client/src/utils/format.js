export function money(amount, currency = 'usd') {
  const value = Number(amount ?? 0);
  return new Intl.NumberFormat('en-US', { style: 'currency', currency: currency.toUpperCase() }).format(value);
}

export function shortDate(value) {
  if (!value) return '';
  return new Intl.DateTimeFormat('en-US', { dateStyle: 'medium' }).format(new Date(value));
}

export function dateTime(value) {
  if (!value) return '';
  return new Intl.DateTimeFormat('en-US', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value));
}

const PAYMENT = {
  PENDING_PAYMENT: { label: 'Awaiting payment', color: 'default' },
  CASH_DUE: { label: 'Cash due', color: 'info' },
  PAID: { label: 'Paid', color: 'success' },
  PAYMENT_FAILED: { label: 'Payment failed', color: 'error' },
  PARTIALLY_REFUNDED: { label: 'Partly refunded', color: 'warning' },
  REFUNDED: { label: 'Refunded', color: 'warning' },
};

const FULFILLMENT = {
  UNFULFILLED: { label: 'Not shipped', color: 'default' },
  PROCESSING: { label: 'Preparing', color: 'info' },
  SHIPPED: { label: 'Shipped', color: 'primary' },
  DELIVERED: { label: 'Delivered', color: 'success' },
  CANCELLED: { label: 'Cancelled', color: 'error' },
};

/** One seller's package of an order (marketplace orders are sent in one package per seller). */
const PACKAGE = {
  NEW: { label: 'New', color: 'warning' },
  ACCEPTED: { label: 'Accepted', color: 'info' },
  PACKED: { label: 'Packed', color: 'info' },
  SHIPPED: { label: 'Shipped', color: 'primary' },
  DELIVERED: { label: 'Delivered', color: 'success' },
  REJECTED: { label: 'Rejected', color: 'error' },
  CANCELLED: { label: 'Cancelled', color: 'error' },
};

export const packageStatus = (s) => PACKAGE[s] ?? { label: s, color: 'default' };
/** The same, in the customer's words. */
const PACKAGE_FOR_CUSTOMER = {
  NEW: 'Ordered', ACCEPTED: 'Being prepared', PACKED: 'Being prepared', SHIPPED: 'On its way',
  DELIVERED: 'Delivered', REJECTED: "Can't be sent", CANCELLED: 'Cancelled',
};
export const customerPackageLabel = (s) => PACKAGE_FOR_CUSTOMER[s] ?? packageStatus(s).label;
/** The steps a package can be put at (rejecting and cancelling have their own buttons). */
export const PACKAGE_STEPS = ['NEW', 'ACCEPTED', 'PACKED', 'SHIPPED', 'DELIVERED'];
export const paymentStatus = (s) => PAYMENT[s] ?? { label: s, color: 'default' };
export const fulfillmentStatus = (s) => FULFILLMENT[s] ?? { label: s, color: 'default' };
export const PAYMENT_STATUSES = Object.keys(PAYMENT);
export const FULFILLMENT_STATUSES = Object.keys(FULFILLMENT);

export const US_STATES = [
  ['AL', 'Alabama'], ['AK', 'Alaska'], ['AZ', 'Arizona'], ['AR', 'Arkansas'], ['CA', 'California'],
  ['CO', 'Colorado'], ['CT', 'Connecticut'], ['DE', 'Delaware'], ['DC', 'District of Columbia'], ['FL', 'Florida'],
  ['GA', 'Georgia'], ['HI', 'Hawaii'], ['ID', 'Idaho'], ['IL', 'Illinois'], ['IN', 'Indiana'], ['IA', 'Iowa'],
  ['KS', 'Kansas'], ['KY', 'Kentucky'], ['LA', 'Louisiana'], ['ME', 'Maine'], ['MD', 'Maryland'],
  ['MA', 'Massachusetts'], ['MI', 'Michigan'], ['MN', 'Minnesota'], ['MS', 'Mississippi'], ['MO', 'Missouri'],
  ['MT', 'Montana'], ['NE', 'Nebraska'], ['NV', 'Nevada'], ['NH', 'New Hampshire'], ['NJ', 'New Jersey'],
  ['NM', 'New Mexico'], ['NY', 'New York'], ['NC', 'North Carolina'], ['ND', 'North Dakota'], ['OH', 'Ohio'],
  ['OK', 'Oklahoma'], ['OR', 'Oregon'], ['PA', 'Pennsylvania'], ['RI', 'Rhode Island'], ['SC', 'South Carolina'],
  ['SD', 'South Dakota'], ['TN', 'Tennessee'], ['TX', 'Texas'], ['UT', 'Utah'], ['VT', 'Vermont'],
  ['VA', 'Virginia'], ['WA', 'Washington'], ['WV', 'West Virginia'], ['WI', 'Wisconsin'], ['WY', 'Wyoming'],
];
