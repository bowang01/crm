/** The limits of an email's files (docs/adr/0018); the server checks them again. */
export const MAX_FILES = 10;
export const MAX_TOTAL_BYTES = 10 * 1024 * 1024;

/** The i18n key of the limit the new files would break, or null when they fit. */
export function attachmentLimitError(
  chosen: readonly { sizeBytes: number }[],
  adding: readonly { size: number }[],
): "messaging.attachmentsTooMany" | "messaging.attachmentsTooLarge" | null {
  if (chosen.length + adding.length > MAX_FILES) return "messaging.attachmentsTooMany";
  const total =
    chosen.reduce((sum, file) => sum + file.sizeBytes, 0) +
    adding.reduce((sum, file) => sum + file.size, 0);
  return total > MAX_TOTAL_BYTES ? "messaging.attachmentsTooLarge" : null;
}

/** A file size for people: KB below one megabyte, MB with one decimal above. */
export function fileSize(bytes: number, locale: string): string {
  if (bytes < 1024 * 1024) {
    return `${Math.max(1, Math.round(bytes / 1024)).toLocaleString(locale)} KB`;
  }
  return `${(bytes / 1024 / 1024).toLocaleString(locale, { maximumFractionDigits: 1 })} MB`;
}
