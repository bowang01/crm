import { describe, expect, it } from "vitest";
import type { NotificationResponse } from "../api/generated/model";
import { notificationPath } from "./notificationLink";

function notification(fields: Partial<NotificationResponse>): NotificationResponse {
  return {
    id: "n-1",
    type: "INVOICE_PAID",
    read: false,
    createdAt: "2026-12-25T00:00:00Z",
    ...fields,
  };
}

describe("notificationPath", () => {
  it("opens the record it is about", () => {
    expect(
      notificationPath(
        notification({ entityType: "PROJECT", entityId: "p-1", recordName: "Kitchen" }),
      ),
    ).toBe("/projects/p-1");
  });

  it("opens nothing for a record the member can no longer open", () => {
    expect(notificationPath(notification({ entityType: "PROJECT", entityId: "p-1" }))).toBe(
      undefined,
    );
  });

  it("opens the Xero settings when syncing with Xero fails, which is about no record", () => {
    expect(notificationPath(notification({ type: "XERO_SYNC_FAILING" }))).toBe("/settings/xero");
  });
});
