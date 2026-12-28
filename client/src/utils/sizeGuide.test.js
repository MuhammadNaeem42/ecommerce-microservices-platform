import { describe, expect, it } from 'vitest';
import { parseSizeGuide, sizeGuideText } from './sizeGuide';

describe('size guides', () => {
  it('reads comma-separated rows, headings first', () => {
    expect(parseSizeGuide('Size, Chest (in)\n\nS, 34-36\nM, 38-40\n')).toEqual({
      columns: ['Size', 'Chest (in)'], rows: [['S', '34-36'], ['M', '38-40']],
    });
  });

  it('reads cells pasted from a spreadsheet, keeping commas inside values and filling short rows', () => {
    expect(parseSizeGuide('Size\tFits\tLength\r\nS\tUK 8, US 4\t\r\nM\tUK 10, US 6\t30')).toEqual({
      columns: ['Size', 'Fits', 'Length'], rows: [['S', 'UK 8, US 4', ''], ['M', 'UK 10, US 6', '30']],
    });
  });

  it('needs a heading row and at least one size', () => {
    expect(parseSizeGuide('')).toBeNull();
    expect(parseSizeGuide('  \n ')).toBeNull();
    expect(parseSizeGuide('Size, Chest')).toBeNull();
  });

  it('turns a saved guide back into text that reads the same', () => {
    const plain = { columns: ['Size', 'Waist'], rows: [['S', '28'], ['M', '']] };
    expect(sizeGuideText(plain)).toBe('Size, Waist\nS, 28\nM,');
    expect(parseSizeGuide(sizeGuideText(plain))).toEqual(plain);

    const commas = { columns: ['Size', 'Fits'], rows: [['S', 'UK 8, US 4']] };
    expect(sizeGuideText(commas)).toBe('Size\tFits\nS\tUK 8, US 4');
    expect(parseSizeGuide(sizeGuideText(commas))).toEqual(commas);
    expect(sizeGuideText(null)).toBe('');
  });
});
