import { useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router";
import { useLogout } from "../api/generated/endpoints/auth-controller/auth-controller";
import { startNewSession } from "./sessionCache";

/** Ends the session; whatever the answer, the app forgets the user and shows the sign-in page. */
export function useSignOut() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const logout = useLogout({
    mutation: {
      onSettled: () => {
        startNewSession(queryClient);
        void navigate("/sign-in", { replace: true });
      },
    },
  });
  return {
    signOut: () => {
      logout.mutate();
    },
    isPending: logout.isPending,
  };
}
