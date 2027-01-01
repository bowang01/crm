import { Navigate, type RouteObject } from "react-router";
import { TEAM_PATH, TeamPage } from "../team/TeamPage";
import { CampaignsPage } from "../campaigns/CampaignsPage";
import { CampaignEditorPage } from "../campaigns/CampaignEditorPage";
import { UnsubscribePage } from "../campaigns/UnsubscribePage";
import { PublicQuotePage } from "../quotes/PublicQuotePage";
import { PublicReviewPage } from "../reviews/PublicReviewPage";
import { CustomerDetailPage } from "../customers/CustomerDetailPage";
import { CustomersPage } from "../customers/CustomersPage";
import { HomePage } from "../home/HomePage";
import { LeadDetailPage } from "../leads/LeadDetailPage";
import { LeadsPage } from "../leads/LeadsPage";
import { InboxPage } from "../inbox/InboxPage";
import { PoolPage } from "../pool/PoolPage";
import { NewLeadPage } from "../leads/NewLeadPage";
import { WinLeadPage } from "../leads/WinLeadPage";
import { InvoicesPage } from "../invoices/InvoicesPage";
import { ProjectDetailPage } from "../projects/ProjectDetailPage";
import { ProjectsPage } from "../projects/ProjectsPage";
import { QuoteDetailPage } from "../quotes/QuoteDetailPage";
import { ChooseBusinessPage } from "../session/ChooseBusinessPage";
import { AccountSetupPage } from "../platform/AccountSetupPage";
import { PlatformPage } from "../platform/PlatformPage";
import { ACCOUNT_SETUP_PATH } from "../platform/setupLink";
import { FORGOT_PASSWORD_PATH, ForgotPasswordPage } from "../session/ForgotPasswordPage";
import { RESET_PASSWORD_PATH, ResetPasswordPage } from "../session/ResetPasswordPage";
import { RequireSession, RequireTenant } from "../session/RequireSession";
import { SignInPage } from "../session/SignInPage";
import { AppLayout } from "../shared/layout/AppLayout";
import { NotificationsPage } from "../notifications/NotificationsPage";
import { NotFoundPage } from "../shared/pages/NotFoundPage";
import { Permission } from "../api/generated/model";
import { RequirePermission } from "../shared/permissions/RequirePermission";
import { MyTasksPage } from "../work/MyTasksPage";
import { MetaCallbackPage } from "../settings/MetaCallbackPage";
import { META_CALLBACK_PATH } from "../settings/metaConnection";
import { SettingsPage } from "../settings/SettingsPage";
import { MySettingsPage } from "../account/MySettingsPage";

export const routes: RouteObject[] = [
  { path: "/sign-in", element: <SignInPage /> },
  { path: ACCOUNT_SETUP_PATH, element: <AccountSetupPage /> },
  { path: FORGOT_PASSWORD_PATH, element: <ForgotPasswordPage /> },
  { path: RESET_PASSWORD_PATH, element: <ResetPasswordPage /> },
  { path: "/unsubscribe", element: <UnsubscribePage /> },
  { path: "/q/:token", element: <PublicQuotePage /> },
  { path: "/r/:token", element: <PublicReviewPage /> },
  // Facebook's return in the small window of connecting: no app shell, and a missing session ends as a failure there
  { path: META_CALLBACK_PATH, element: <MetaCallbackPage /> },
  {
    element: <RequireSession />,
    children: [
      { path: "/choose-business", element: <ChooseBusinessPage /> },
      // Platform admins only, with no business needed (docs/adr/0017)
      { path: "/platform", element: <PlatformPage /> },
      {
        element: <RequireTenant />,
        children: [
          {
            element: <AppLayout />,
            children: [
              { index: true, element: <HomePage /> },
              { path: "customers", element: <CustomersPage /> },
              { path: "customers/:id", element: <CustomerDetailPage /> },
              { path: "leads", element: <LeadsPage /> },
              { path: "leads/new", element: <NewLeadPage /> },
              { path: "leads/:id", element: <LeadDetailPage /> },
              { path: "leads/:id/win", element: <WinLeadPage /> },
              {
                element: <RequirePermission permission={Permission.USE_POOL} />,
                children: [{ path: "pool", element: <PoolPage /> }],
              },
              {
                element: <RequirePermission permission={Permission.USE_CAMPAIGNS} />,
                children: [
                  { path: "campaigns", element: <CampaignsPage /> },
                  { path: "campaigns/new", element: <CampaignEditorPage /> },
                  { path: "campaigns/:id", element: <CampaignEditorPage /> },
                ],
              },
              // Every member has Assigned to me; USE_INBOX only adds the shared mailbox inside the page
              { path: "inbox", element: <InboxPage /> },
              { path: "inbox/:id", element: <InboxPage /> },
              { path: "invoices", element: <InvoicesPage /> },
              { path: "projects", element: <ProjectsPage /> },
              { path: "projects/:id", element: <ProjectDetailPage /> },
              { path: "tasks", element: <MyTasksPage /> },
              { path: "notifications", element: <NotificationsPage /> },
              { path: "quotes/:id", element: <QuoteDetailPage /> },
              // Members, teams and roles moved from the settings to the Team page; old links still land there
              ...["members", "teams", "roles"].map((section) => ({
                path: `settings/${section}`,
                element: <Navigate to={`${TEAM_PATH}/${section}`} replace />,
              })),
              { path: "settings/:section?", element: <SettingsPage /> },
              { path: "team/:section?", element: <TeamPage /> },
              { path: "my-settings", element: <MySettingsPage /> },
              { path: "*", element: <NotFoundPage /> },
            ],
          },
        ],
      },
    ],
  },
];
