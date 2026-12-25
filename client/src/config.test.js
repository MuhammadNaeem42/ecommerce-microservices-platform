import { describe, expect, it } from 'vitest';
import { imageSrc } from './config';

describe('imageSrc', () => {
  it('serves uploaded images through the catalog route', () => {
    expect(imageSrc('/images/abc.webp')).toBe('/api/catalog/images/abc.webp');
  });
  it('keeps external URLs and handles missing images', () => {
    expect(imageSrc('https://cdn.example.com/a.jpg')).toBe('https://cdn.example.com/a.jpg');
    expect(imageSrc(null)).toBeNull();
  });
});
