import {
  ActionIcon,
  Badge,
  Button,
  Card,
  Checkbox,
  type CSSVariablesResolver,
  createTheme,
  type MantineColorsTuple,
  Menu,
  Modal,
  Paper,
  Popover,
  Tabs,
  Tooltip,
} from "@mantine/core";

/**
 * Colours, radius and component defaults live here, never on single pages.
 *
 * The look is "soft UI": white cards without borders floating on a pale mist page, large rounded
 * corners (16px for controls, 24px for cards), soft shadows tinted slate or indigo instead of grey
 * lines, one indigo accent and an 8px spacing system, with a light sidebar (see AppLayout). Hover
 * lifts controls a little and pressing sinks them back (see global.css).
 */

/**
 * Indigo 50–900; shade 5 (#6366f1) is the accent for glows and highlights. Filled buttons use shade 6
 * (#4f46e5) because white text on #6366f1 falls just short of WCAG AA contrast.
 */
const indigo: MantineColorsTuple = [
  "#eef2ff",
  "#e0e7ff",
  "#c7d2fe",
  "#a5b4fc",
  "#818cf8",
  "#6366f1",
  "#4f46e5",
  "#4338ca",
  "#3730a3",
  "#312e81",
];

/** Blue stays for information (alerts, figures); the brand colour is indigo. */
const blue: MantineColorsTuple = [
  "#eff6ff",
  "#dbeafe",
  "#bfdbfe",
  "#93c5fd",
  "#60a5fa",
  "#3b82f6",
  "#2563eb",
  "#1d4ed8",
  "#1e40af",
  "#1e3a8a",
];

/**
 * Cool slate greys. Mantine uses gray-4 for input borders and gray-6 for dimmed text, so the shades are
 * placed to give #cbd5e1 borders and #64748b secondary text. Shade 1 (#f1f5f9) is the mist page.
 */
const gray: MantineColorsTuple = [
  "#f8fafc",
  "#f1f5f9",
  "#e9eef4",
  "#e2e8f0",
  "#cbd5e1",
  "#94a3b8",
  "#64748b",
  "#475569",
  "#334155",
  "#1e293b",
];

export const theme = createTheme({
  colors: { indigo, blue, gray },
  primaryColor: "indigo",
  primaryShade: 6,
  // Never pure black: the darkest text is a deep slate
  black: "#1e293b",
  defaultRadius: "md",
  cursorType: "pointer",
  focusRing: "auto",
  fontFamily:
    'Inter, ui-sans-serif, system-ui, -apple-system, "Segoe UI", Roboto, "Helvetica Neue", sans-serif',
  fontFamilyMonospace: 'ui-monospace, "JetBrains Mono", "Cascadia Code", Consolas, monospace',
  headings: {
    fontWeight: "600",
    sizes: {
      h1: { fontSize: "28px", lineHeight: "1.3" },
      h2: { fontSize: "24px", lineHeight: "1.3" },
      h3: { fontSize: "20px", lineHeight: "1.4" },
      h4: { fontSize: "16px", lineHeight: "1.4" },
      h5: { fontSize: "14px", lineHeight: "1.45" },
    },
  },
  // 8px system: 8, 12, 16, 24, 32
  spacing: { xs: "8px", sm: "12px", md: "16px", lg: "24px", xl: "32px" },
  // Controls 16px (md), cards 24px (lg); small parts (checkboxes, tooltips) stay smaller
  radius: { xs: "6px", sm: "10px", md: "16px", lg: "24px", xl: "32px" },
  // Soft, wide blurs tinted slate; the largest (dialogs) carries a hint of indigo
  shadows: {
    xs: "0 2px 8px rgba(148, 163, 184, 0.18)",
    sm: "0 6px 18px rgba(148, 163, 184, 0.20)",
    md: "0 12px 32px rgba(148, 163, 184, 0.25)",
    lg: "0 18px 40px rgba(148, 163, 184, 0.30)",
    xl: "0 24px 56px rgba(99, 102, 241, 0.18)",
  },
  components: {
    Card: Card.extend({ defaultProps: { radius: "lg", padding: "lg", shadow: "md" } }),
    Paper: Paper.extend({ defaultProps: { radius: "lg" } }),
    Button: Button.extend({ defaultProps: { fw: 500 } }),
    ActionIcon: ActionIcon.extend({
      defaultProps: { variant: "subtle", color: "gray", radius: "xl" },
    }),
    Badge: Badge.extend({ defaultProps: { variant: "light", radius: "xl" } }),
    Checkbox: Checkbox.extend({ defaultProps: { radius: "xs" } }),
    Menu: Menu.extend({ defaultProps: { shadow: "lg", radius: "md" } }),
    Popover: Popover.extend({ defaultProps: { shadow: "lg", radius: "md" } }),
    Modal: Modal.extend({
      defaultProps: {
        radius: "lg",
        shadow: "xl",
        overlayProps: { backgroundOpacity: 0.25, blur: 4 },
      },
    }),
    Tooltip: Tooltip.extend({ defaultProps: { radius: "sm", openDelay: 300, withArrow: true } }),
    Tabs: Tabs.extend({ defaultProps: { radius: "md" } }),
  },
});

/**
 * Softer lines than Mantine's default, plus the app's own variables: the page behind the cards, the
 * sidebar palette and the soft-UI shadows and halos (used by global.css and AppLayout).
 */
export const cssVariablesResolver: CSSVariablesResolver = (resolved) => ({
  variables: {
    // A light sidebar: white, floating beside the page; the current page is a pale indigo pill
    "--crm-sidebar-bg": resolved.white,
    "--crm-sidebar-text": resolved.colors.gray[7],
    "--crm-sidebar-strong": resolved.black,
    "--crm-sidebar-muted": resolved.colors.gray[5],
    "--crm-sidebar-hover": resolved.colors.gray[1],
    "--crm-sidebar-active": resolved.colors.indigo[0],
    "--crm-sidebar-active-text": resolved.colors.indigo[7],
    "--crm-sidebar-line": resolved.colors.gray[2],
    "--crm-accent": resolved.colors.indigo[5],
    "--crm-accent-soft": "rgba(99, 102, 241, 0.10)",
    "--crm-input-fill": resolved.colors.gray[1],
    "--crm-button-shadow": "0 6px 16px rgba(99, 102, 241, 0.25)",
    "--crm-button-shadow-hover": "0 12px 24px rgba(99, 102, 241, 0.32)",
    "--crm-button-shadow-pressed": "inset 0 4px 10px rgba(67, 56, 202, 0.28)",
    "--crm-card-shadow-hover": "0 20px 44px rgba(99, 102, 241, 0.20)",
    "--crm-focus-halo": "rgba(99, 102, 241, 0.20)",
    "--crm-error-halo": "rgba(239, 68, 68, 0.18)",
  },
  light: {
    "--mantine-color-default-border": resolved.colors.gray[2],
    "--mantine-color-default-hover": resolved.colors.gray[0],
    "--mantine-color-dimmed": resolved.colors.gray[6],
    "--crm-page-bg": resolved.colors.gray[1],
  },
  dark: {},
});
