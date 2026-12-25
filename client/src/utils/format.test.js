import { describe, expect, it } from 'vitest';
import { fulfillmentStatus, money, paymentStatus } from './format';

describe('format', () => {
  it('formats money from numbers and decimal strings', () => {
    expect(money(1234.5)).toBe('$1,234.50');
    expect(money('19.99')).toBe('$19.99');
    expect(money(null)).toBe('$0.00');
    expect(money(10, 'eur')).toBe('€10.00');
  });

  it('labels statuses and falls back to the raw value', () => {
    expect(paymentStatus('PARTIALLY_REFUNDED').label).toBe('Partly refunded');
    expect(fulfillmentStatus('UNFULFILLED').label).toBe('Not shipped');
    expect(paymentStatus('SOMETHING_NEW')).toEqual({ label: 'SOMETHING_NEW', color: 'default' });
  });
});
