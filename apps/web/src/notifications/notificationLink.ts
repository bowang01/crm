import type { NotificationResponse } from "../api/generated/model";

/**
 * Where a notification leads: its record, or My tasks for a task. Trouble syncing with Xero leads to its settings.
 * Empty for a record the member can no longer open (it has no name then).
 */
export function notificationPath(notification: NotificationResponse): string | undefined {
  if (notification.type === "XERO_SYNC_FAILING") return "/settings/xero";
  const { entityType, entityId } = notification;
  if (entityType === undefined || notification.recordName === undefined) return undefined;
  if (entityType === "TASK") return "/tasks";
  if (entityId === undefined) return undefined;
  switch (entityType) {
    case "CUSTOMER":
      return `/customers/${entityId}`;
    case "LEAD":
      return `/leads/${entityId}`;
    case "PROJECT":
      return `/projects/${entityId}`;
    case "QUOTE":
      return `/quotes/${entityId}`;
  }
}
