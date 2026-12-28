/**
 * Size guides are written as text: one row per line, headings first, values separated by tabs (pasted from a
 * spreadsheet) or else commas. The catalog service checks and stores them; this mirrors its reading of the text
 * for the live preview in the admin.
 */
export function parseSizeGuide(text) {
  if (!text?.trim()) return null;
  const separator = text.includes('\t') ? '\t' : ',';
  const rows = text.split(/\r?\n/).filter((line) => line.trim()).map((line) => {
    const cells = line.split(separator).map((c) => c.trim());
    while (cells.length > 1 && cells[cells.length - 1] === '') cells.pop();
    return cells;
  });
  if (rows.length < 2) return null;
  const [columns, ...body] = rows;
  return { columns, rows: body.map((r) => [...r, ...Array(Math.max(0, columns.length - r.length)).fill('')]) };
}

/** Back to text for editing: commas, unless a value has one (then tabs). */
export function sizeGuideText(guide) {
  if (!guide) return '';
  const all = [guide.columns, ...guide.rows];
  const separator = all.some((row) => row.some((cell) => cell.includes(','))) ? '\t' : ', ';
  return all.map((row) => row.join(separator).trimEnd()).join('\n');
}
