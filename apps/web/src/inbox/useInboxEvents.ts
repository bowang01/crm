import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef } from "react";
import { useTranslation } from "react-i18next";
import { useMatch, useNavigate } from "react-router";
import {
  getConversation,
  useGetInboxSummary,
} from "../api/generated/endpoints/inbox-controller/inbox-controller";
import { refreshInbox } from "./inboxCache";
import { parseInboxEvent, tabTitle } from "./inboxEvents";

/** The stream is left out of the generated client: orval cannot write an EventSource (orval.config.ts). */
const EVENTS_URL = "/api/v1/inbox/events";
/** After the server closes the stream for good (signed out, tenant switched, server restart), try again later. */
const RETRY_MS = 60_000;

/**
 * Live inbox (docs/adr/0018): listens to the server's event stream while the app is open, reads the inbox again on
 * every event and tells the member about new mail in a notification, unless that conversation is already open. The
 * unread count goes into the tab title. The 60-second refetch of the summary stays as the fall-back.
 *
 * @param streamKey changes when the member or business changes, so the stream is opened again for the new one
 */
export function useInboxEvents(streamKey: string) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const openId = useMatch("/inbox/:id")?.params.id;
  const unread = useGetInboxSummary({ query: { refetchInterval: 60_000 } }).data?.unread;
  // Read inside the stream handler, which is not set up again when the open conversation changes
  const latest = useRef({ openId, t, navigate });
  useEffect(() => {
    latest.current = { openId, t, navigate };
  }, [openId, t, navigate]);

  useEffect(() => {
    document.title = tabTitle(t("app.name"), unread);
  }, [t, unread]);

  useEffect(() => {
    let source: EventSource | undefined;
    let retry: ReturnType<typeof setTimeout> | undefined;
    let stopped = false;

    const announce = async (conversationId: string) => {
      const conversation = await getConversation(conversationId);
      if (stopped || !conversation.mayRead || latest.current.openId === conversationId) return;
      const { t: translate, navigate: go } = latest.current;
      notifications.show({
        id: `inbox-${conversationId}`,
        title: translate("inbox.live.title", {
          name: conversation.outsideName ?? conversation.outsideEmail,
        }),
        message: conversation.subject ?? translate("inbox.noSubject"),
        style: { cursor: "pointer" },
        onClick: () => {
          notifications.hide(`inbox-${conversationId}`);
          void go(`/inbox/${conversationId}`);
        },
      });
    };

    const open = () => {
      source = new EventSource(EVENTS_URL, { withCredentials: true });
      source.onopen = () => {
        // Anything that arrived while the stream was down is read now
        void refreshInbox(queryClient);
      };
      source.onmessage = (message: MessageEvent<unknown>) => {
        const event = parseInboxEvent(message.data);
        if (event === undefined) return;
        void refreshInbox(queryClient);
        if (event.type === "MESSAGE") {
          // A conversation the member may not open, or one that is gone, gives no notice
          announce(event.conversationId).catch(() => undefined);
        }
      };
      source.onerror = () => {
        // The browser reconnects by itself unless the stream is closed for good
        if (source?.readyState === EventSource.CLOSED && !stopped) {
          source.close();
          retry = setTimeout(open, RETRY_MS);
        }
      };
    };

    if (typeof EventSource !== "undefined") open();
    return () => {
      stopped = true;
      clearTimeout(retry);
      source?.close();
    };
  }, [queryClient, streamKey]);
}
