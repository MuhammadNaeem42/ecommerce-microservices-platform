import { describe, expect, it } from 'vitest';
import { errorMessage, fieldErrors, toQuery } from './api';

describe('api helpers', () => {
  it('builds query strings without empty values', () => {
    expect(toQuery({ q: 'red shirt', page: 0, brand: '', sort: undefined, size: null })).toBe('?q=red+shirt&page=0');
    expect(toQuery({})).toBe('');
  });

  it('prefers the server message and explains network and server failures', () => {
    expect(errorMessage({ status: 409, data: { error: 'Only 2 of Tee left.' } })).toBe('Only 2 of Tee left.');
    expect(errorMessage({ status: 'FETCH_ERROR' })).toMatch(/could not be reached/);
    expect(errorMessage({ status: 503 })).toMatch(/server had a problem/);
    expect(errorMessage(undefined)).toBeNull();
  });

  it('reads field errors', () => {
    expect(fieldErrors({ data: { details: { email: 'Enter a valid email' } } })).toEqual({ email: 'Enter a valid email' });
    expect(fieldErrors(undefined)).toEqual({});
  });
});
