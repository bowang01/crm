/** After a delete emptied a later page, go back one page. */
export function previousPageIfEmpty(page: number, items: unknown[] | undefined): number {
  return page > 1 && items !== undefined && items.length === 0 ? page - 1 : page;
}
