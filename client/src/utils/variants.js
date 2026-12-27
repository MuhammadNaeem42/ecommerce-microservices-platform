/** The variant with this colour and size (either may be absent when the product varies by only one). */
export function findVariant(variants, color, size) {
  const hasColors = variants.some((v) => v.color);
  const hasSizes = variants.some((v) => v.size);
  if ((hasColors && !color) || (hasSizes && !size)) return null;
  return variants.find((v) => (v.color ?? null) === (color ?? null) && (v.size ?? null) === (size ?? null)) ?? null;
}
