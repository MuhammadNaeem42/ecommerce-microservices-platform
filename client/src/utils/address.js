import { US_STATES } from './format';

/** The parts of a delivery address, as the checkout and the address book send them. */
export const ADDRESS_KEYS = ['firstName', 'lastName', 'phoneNumber', 'addressLine1', 'addressLine2', 'city', 'stateCode', 'zipCode'];

export const PHONE_RULE = { pattern: { value: /^\(?\d{3}\)?[-. ]?\d{3}[-. ]?\d{4}$/, message: 'Enter a 10-digit phone number' } };
export const ZIP_RULE = { pattern: { value: /^\d{5}(-\d{4})?$/, message: 'Enter a valid ZIP code' } };

const stateName = (code) => US_STATES.find(([c]) => c === code)?.[1] ?? code;

/** Lines to show an address: name, street, city, phone. */
export function addressLines(a) {
  return [
    `${a.firstName} ${a.lastName}`.trim(),
    [a.addressLine1, a.addressLine2].filter(Boolean).join(', '),
    `${a.city}, ${a.stateCode} ${a.zipCode}`,
    a.phoneNumber,
  ];
}

/** One line, for a radio option: "1 Main St, Austin, Texas". */
export const shortAddress = (a) => `${a.addressLine1}, ${a.city}, ${stateName(a.stateCode)}`;

/** Only the address parts of a form's values, with an empty second line as null. */
export function pickAddress(values) {
  const picked = Object.fromEntries(ADDRESS_KEYS.map((k) => [k, (values[k] ?? '').trim()]));
  return { ...picked, addressLine2: picked.addressLine2 || null };
}

const norm = (v) => (v ?? '').trim().toLowerCase().replace(/\s+/g, ' ');
const digits = (v) => (v ?? '').replace(/\D/g, '');

/** True when two addresses deliver to the same place for the same person (spacing, case and phone format aside). */
export function sameAddress(a, b) {
  return ADDRESS_KEYS.every((k) => (k === 'phoneNumber' ? digits(a[k]) === digits(b[k]) : norm(a[k]) === norm(b[k])));
}
