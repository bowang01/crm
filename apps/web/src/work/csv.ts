/**
 * One cell of a CSV file. Text that a spreadsheet would run as a formula gets a leading apostrophe,
 * because activities can hold words typed by people outside the business.
 */
function cell(value: string): string {
  const safe = /^[=+\-@\t\r]/.test(value) ? `'${value}` : value;
  return `"${safe.replaceAll('"', '""')}"`;
}

/** Rows as CSV text, with the mark that makes Excel read it as UTF-8. */
export function toCsv(rows: string[][]): string {
  return `\ufeff${rows.map((row) => row.map(cell).join(",")).join("\r\n")}`;
}
