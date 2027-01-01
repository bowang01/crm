/**
 * Where a business asks for an account of its own: there is no sign-up, accounts are opened by the platform
 * (docs/adr/0017, docs/adr/0024).
 */
export const SUPPORT_EMAIL = "support@bowang.tech";

/** A mailto link to support with the subject filled in. */
export function accountRequestLink(subject: string): string {
  return `mailto:${SUPPORT_EMAIL}?subject=${encodeURIComponent(subject)}`;
}
