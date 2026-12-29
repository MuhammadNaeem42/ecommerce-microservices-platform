import { describe, expect, it } from 'vitest';
import { CODE128_PATTERNS, code128Bars, code128Values } from './code128';

describe('Code 128 barcodes', () => {
  it('has a well-formed symbol table', () => {
    expect(CODE128_PATTERNS).toHaveLength(107);
    CODE128_PATTERNS.forEach((p, value) => {
      const modules = [...p].reduce((sum, w) => sum + Number(w), 0);
      expect(modules, `symbol ${value}`).toBe(value === 106 ? 13 : 11);
    });
    expect(new Set(CODE128_PATTERNS).size).toBe(107);
  });

  it('starts with set B and ends with the checksum and stop', () => {
    // 104 + 17×1 + 22×2 + 13×3 + 19×4 = 280; 280 mod 103 = 74
    expect(code128Values('16-3')).toEqual([104, 17, 22, 13, 19, 74, 106]);
  });

  it('lays the bars out with a quiet zone either side', () => {
    const { bars, total } = code128Bars('16-3');
    // start, 4 characters and the checksum are 11 modules each, stop 13, plus 10 on each side
    expect(total).toBe(6 * 11 + 13 + 20);
    expect(bars[0]).toEqual({ x: 10, width: 2 });
    expect(() => code128Bars('café')).toThrow();
  });
});
