import { createTheme } from "@mantine/core";

/** Colours, radius and component defaults live here, never on single pages. */
export const theme = createTheme({
  primaryColor: "indigo",
  primaryShade: 7,
  defaultRadius: "md",
  cursorType: "pointer",
  fontFamily: '"Segoe UI", system-ui, -apple-system, Roboto, "Helvetica Neue", sans-serif',
  headings: { fontWeight: "650" },
});
