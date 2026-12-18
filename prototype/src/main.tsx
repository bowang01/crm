import {
  Badge,
  Card,
  createTheme,
  type CSSVariablesResolver,
  MantineProvider,
  Modal,
  Tooltip,
} from "@mantine/core";
import { DatesProvider } from "@mantine/dates";
import { ModalsProvider } from "@mantine/modals";
import { Notifications } from "@mantine/notifications";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter, Navigate, Route, Routes } from "react-router";
import "@mantine/core/styles.css";
import "@mantine/dates/styles.css";
import "@mantine/notifications/styles.css";
import "@mantine/schedule/styles.css";
import "@mantine/spotlight/styles.css";
import "mantine-datatable/styles.css";
import "dayjs/locale/en-gb";
import "./i18n";
import "./styles.css";
import { AppLayout } from "./layout";
import { AccountRedirect } from "./pages/AccountDetail";
import { CampaignEditor } from "./pages/CampaignEditor";
import { Campaigns } from "./pages/Campaigns";
import { ContactDetail } from "./pages/Contacts";
import { ContactList } from "./pages/ContactList";
import { Home } from "./pages/Home";
import { Inbox } from "./pages/Inbox";
import { LeadDetail } from "./pages/LeadDetail";
import { LeadList } from "./pages/LeadList";
import { MyTasks } from "./pages/MyTasks";
import { NewLead } from "./pages/NewLead";
import { Pool } from "./pages/Pool";
import { ProjectDetail, ProjectList } from "./pages/Projects";
import { Settings } from "./pages/Settings";
import { WinLead } from "./pages/WinLead";
import { CustomerQuote } from "./quotes";
import { CustomerReview } from "./service";
import { StoreProvider } from "./store";

const theme = createTheme({
  primaryColor: "indigo",
  primaryShade: 7,
  defaultRadius: "md",
  cursorType: "pointer",
  fontFamily: '"Segoe UI", system-ui, -apple-system, Roboto, "Helvetica Neue", sans-serif',
  headings: { fontWeight: "650" },
  components: {
    Card: Card.extend({
      defaultProps: { withBorder: true, shadow: "xs", padding: "lg", radius: "lg" },
    }),
    Badge: Badge.extend({
      // Never cut off a label in a narrow table column.
      defaultProps: { variant: "light", tt: "none", fw: 600, miw: "max-content" },
    }),
    Modal: Modal.extend({
      defaultProps: { radius: "lg", centered: true },
      styles: { title: { fontWeight: 600 } },
    }),
    Tooltip: Tooltip.extend({ defaultProps: { withArrow: true, openDelay: 200 } }),
  },
});

// The default grey for secondary text and placeholders is hard to read.
const readableGreys: CSSVariablesResolver = () => ({
  variables: {},
  light: {
    "--mantine-color-dimmed": "#5c6670",
    "--mantine-color-placeholder": "#747d86",
    "--mantine-color-body": "#ffffff",
  },
  dark: {},
});

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <MantineProvider theme={theme} cssVariablesResolver={readableGreys} forceColorScheme="light">
      <DatesProvider settings={{ locale: "en-gb", firstDayOfWeek: 1, weekendDays: [] }}>
        <Notifications position="top-center" />
        <StoreProvider>
          <ModalsProvider>
            <BrowserRouter>
              <Routes>
                <Route path="customer/quote/:id" element={<CustomerQuote />} />
                <Route path="customer/review/:id" element={<CustomerReview />} />
                <Route element={<AppLayout />}>
                  <Route index element={<Navigate to="/home" replace />} />
                  <Route path="leads" element={<LeadList />} />
                  <Route path="leads/new" element={<NewLead />} />
                  <Route path="leads/:id" element={<LeadDetail />} />
                  <Route path="leads/:id/win" element={<WinLead />} />
                  <Route path="accounts" element={<Navigate replace to="/contacts" />} />
                  <Route path="accounts/:id" element={<AccountRedirect />} />
                  <Route path="home" element={<Home />} />
                  <Route path="contacts" element={<ContactList />} />
                  <Route path="contacts/:id" element={<ContactDetail />} />
                  <Route path="tasks" element={<MyTasks />} />
                  <Route path="pool" element={<Pool />} />
                  <Route path="inbox" element={<Inbox />} />
                  <Route path="inbox/:id" element={<Inbox />} />
                  <Route path="projects" element={<ProjectList />} />
                  <Route path="projects/:id" element={<ProjectDetail />} />
                  <Route path="campaigns" element={<Campaigns />} />
                  <Route path="campaigns/:id" element={<CampaignEditor />} />
                  <Route path="settings/:section?" element={<Settings />} />
                  <Route path="*" element={<Navigate to="/home" replace />} />
                </Route>
              </Routes>
            </BrowserRouter>
          </ModalsProvider>
        </StoreProvider>
      </DatesProvider>
    </MantineProvider>
  </StrictMode>,
);
