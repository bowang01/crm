import { type MantineTheme, useMantineTheme } from "@mantine/core";
import { useMediaQuery } from "@mantine/hooks";

/**
 * The three screen sizes the app is laid out for, on the theme's breakpoints (the same ones
 * hiddenFrom / visibleFrom and global.css use): mobile below sm (768px), tablet from sm to below
 * lg (1200px), desktop from lg.
 */

/** For mantine-datatable's visibleMediaQuery: show a column from tablet width up. */
export const fromTablet = (theme: MantineTheme) => `(min-width: ${theme.breakpoints.sm})`;

/** For mantine-datatable's visibleMediaQuery: show a column from a small laptop (992px) up. */
export const fromLaptop = (theme: MantineTheme) => `(min-width: ${theme.breakpoints.md})`;

/** For mantine-datatable's visibleMediaQuery: show a column on desktop only. */
export const fromDesktop = (theme: MantineTheme) => `(min-width: ${theme.breakpoints.lg})`;

/** "Narrower than this breakpoint", in the form Mantine's own hiddenFrom uses. */
function below(breakpoint: string): string {
  return `(max-width: calc(${breakpoint} - 0.1px))`;
}

/**
 * Reads the media query on the first render already. Mantine's default answers false first and
 * corrects itself after mounting, which would draw every page in its desktop layout for a moment.
 * The app only renders in the browser, so reading it at once is safe.
 */
function useMatches(query: string): boolean {
  return useMediaQuery(query, undefined, { getInitialValueInEffect: false });
}

/** True on a phone (below sm, 768px). */
export function useIsMobile(): boolean {
  return useMatches(below(useMantineTheme().breakpoints.sm));
}

/** True on a tablet (sm to below lg, 768px to 1199px). */
export function useIsTablet(): boolean {
  const { breakpoints } = useMantineTheme();
  return useMatches(`(min-width: ${breakpoints.sm}) and ${below(breakpoints.lg)}`);
}

/** True below md (992px): phones and portrait tablets, where a side menu next to the content does not fit. */
export function useIsNarrow(): boolean {
  return useMatches(below(useMantineTheme().breakpoints.md));
}
