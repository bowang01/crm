import { useState } from "react";
import { createBrowserRouter, RouterProvider } from "react-router";
import { useReloadOnSessionChange } from "../session/sessionCache";
import { AppProviders } from "./AppProviders";
import { createQueryClient } from "./queryClient";
import { routes } from "./routes";

const router = createBrowserRouter(routes);

export function App() {
  const [queryClient] = useState(createQueryClient);
  useReloadOnSessionChange();

  return (
    <AppProviders queryClient={queryClient}>
      <RouterProvider router={router} />
    </AppProviders>
  );
}
