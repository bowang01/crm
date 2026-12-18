import type { RouteObject } from "react-router";
import { HomePage } from "../home/HomePage";
import { AppLayout } from "../shared/layout/AppLayout";
import { NotFoundPage } from "../shared/pages/NotFoundPage";

export const routes: RouteObject[] = [
  {
    element: <AppLayout />,
    children: [
      { index: true, element: <HomePage /> },
      { path: "*", element: <NotFoundPage /> },
    ],
  },
];
