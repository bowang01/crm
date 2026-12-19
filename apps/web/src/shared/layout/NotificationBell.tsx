import { ActionIcon, Indicator } from "@mantine/core";
import { Bell } from "lucide-react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useGetUnreadNotificationCount } from "../../api/generated/endpoints/notification-controller/notification-controller";

const REFRESH_MS = 60_000;

/** The bell in the top bar: how many notifications are unread, and the way to the notification page. */
export function NotificationBell() {
  const { t } = useTranslation();
  const count = useGetUnreadNotificationCount({ query: { refetchInterval: REFRESH_MS } });
  // A failed count only hides the badge; the page itself shows the error
  const unread = count.data?.count ?? 0;

  return (
    <Indicator
      disabled={unread === 0}
      label={unread > 99 ? "99+" : unread}
      size={16}
      color="red"
      offset={4}
    >
      <ActionIcon
        component={Link}
        to="/notifications"
        variant="subtle"
        color="gray"
        size="lg"
        aria-label={
          unread > 0 ? t("notification.bellUnread", { count: unread }) : t("notification.bell")
        }
      >
        <Bell size={18} />
      </ActionIcon>
    </Indicator>
  );
}
