import { notifications } from "@mantine/notifications";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import type { CustomerResponse } from "../api/generated/model";

/**
 * Whether the member may still open a customer after it was added or handed over: a customer given to
 * a colleague outside the member's scope cannot be opened by them. While the session is still loading
 * the customer counts as visible; the server has the last word anyway.
 */
export function useMaySeeCustomer(): (customer: CustomerResponse) => boolean {
  const session = useGetSession().data;
  const role = session?.currentTenant?.role;
  const team = session?.currentTenant?.team;
  const me = session?.user;

  return (customer) =>
    role === undefined ||
    role.scope === "ALL" ||
    customer.owner === undefined ||
    customer.owner.id === me?.id ||
    (role.scope === "TEAM" && team !== undefined && customer.team?.id === team.id);
}

/** After a customer was added: opens it when the member may see it, or tells them whom it went to. */
export function useShowCustomer(): (customer: CustomerResponse) => void {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const maySee = useMaySeeCustomer();

  return (customer) => {
    if (maySee(customer)) {
      void navigate(`/customers/${customer.id}`);
    } else {
      notifications.show({
        message: t("customer.addedForColleague", { name: customer.owner?.name ?? "" }),
      });
    }
  };
}
