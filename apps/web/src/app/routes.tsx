import type { RouteObject } from "react-router";
import { HomePage } from "../home/HomePage";
import { ChooseBusinessPage } from "../session/ChooseBusinessPage";
import { RequireSession, RequireTenant } from "../session/RequireSession";
import { SignInPage } from "../session/SignInPage";
import { AppLayout } from "../shared/layout/AppLayout";
import { NotFoundPage } from "../shared/pages/NotFoundPage";

export const routes: RouteObject[] = [
  { path: "/sign-in", element: <SignInPage /> },
  {
    element: <RequireSession />,
    children: [
      { path: "/choose-business", element: <ChooseBusinessPage /> },
      {
        element: <RequireTenant />,
        children: [
          {
            element: <AppLayout />,
            children: [
              { index: true, element: <HomePage /> },
              { path: "*", element: <NotFoundPage /> },
            ],
          },
        ],
      },
    ],
  },
];
