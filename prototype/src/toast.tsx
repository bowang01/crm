import { notifications } from "@mantine/notifications";
import { Check, Info, TriangleAlert } from "lucide-react";
import type { ReactNode } from "react";

const show =
  (color: string, icon: ReactNode, autoClose: number) => (message: ReactNode, id?: string) =>
    notifications.show({ id, message, color, icon, autoClose: id ? 8000 : autoClose });

/** Short messages after an action. One with an id stays longer, so it can offer an undo. */
export const toast = {
  success: show("teal", <Check size={16} />, 3000),
  info: show("blue", <Info size={16} />, 3000),
  warning: show("orange", <TriangleAlert size={16} />, 5000),
  hide: (id: string) => notifications.hide(id),
};
