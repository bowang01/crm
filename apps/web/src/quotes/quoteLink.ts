/** The page the customer opens to read, accept or decline the quote (docs/adr/0010). */
export function quoteLink(token: string): string {
  return `${window.location.origin}/q/${token}`;
}
