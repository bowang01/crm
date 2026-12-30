import { Anchor, Group, Loader, Text } from "@mantine/core";
import { Ellipsis, ImageOff } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { useGetMessageHtml } from "../api/generated/endpoints/inbox-controller/inbox-controller";
import type { ThreadMessage } from "../api/generated/model";
import { frameDocument, hasRemoteImages } from "./mailFrame";
import { splitHtml, splitText } from "./mailQuote";

/** The whole email: its own layout in a sandboxed frame, or its text (docs/adr/0019). */
export function MailBody({
  conversationId,
  message,
}: {
  conversationId: string;
  message: ThreadMessage;
}) {
  if (!message.hasHtml) {
    return <MailText text={message.body} />;
  }
  return <MailFrame conversationId={conversationId} message={message} />;
}

function MailText({ text }: { text: string }) {
  const [showQuoted, setShowQuoted] = useState(false);
  const split = splitText(text);
  return (
    <>
      <Text size="sm" style={{ whiteSpace: "pre-wrap", wordBreak: "break-word" }}>
        {showQuoted || split.quoted === "" ? text : split.reply}
      </Text>
      {split.quoted !== "" && <QuoteToggle shown={showQuoted} onToggle={setShowQuoted} />}
    </>
  );
}

/** Shows or hides the earlier mail a reply quotes, folded away at first. */
function QuoteToggle({ shown, onToggle }: { shown: boolean; onToggle: (shown: boolean) => void }) {
  const { t } = useTranslation();
  return (
    <Anchor
      component="button"
      type="button"
      size="xs"
      c="dimmed"
      mt={4}
      onClick={() => {
        onToggle(!shown);
      }}
    >
      <Group gap={4}>
        <Ellipsis size={14} />
        {shown ? t("inbox.hideQuoted") : t("inbox.showQuoted")}
      </Group>
    </Anchor>
  );
}

function MailFrame({
  conversationId,
  message,
}: {
  conversationId: string;
  message: ThreadMessage;
}) {
  const { t } = useTranslation();
  const html = useGetMessageHtml(conversationId, message.id, { query: { staleTime: Infinity } });
  const [showRemote, setShowRemote] = useState(false);
  const [showQuoted, setShowQuoted] = useState(false);
  const [height, setHeight] = useState(40);
  const frame = useRef<HTMLIFrameElement>(null);
  const observer = useRef<ResizeObserver | null>(null);
  const split = html.data === undefined ? undefined : splitHtml(html.data.html);
  const shown =
    split === undefined
      ? undefined
      : showQuoted || split.quoted === ""
        ? html.data?.html
        : split.reply;
  const page =
    shown === undefined ? undefined : frameDocument(shown, showRemote, window.location.origin);

  useEffect(
    () => () => {
      observer.current?.disconnect();
    },
    [],
  );

  // Same origin without scripts: the page can read the frame's height, the mail cannot run anything.
  // onLoad is attached when the frame is made, so a quick load of srcDoc is not missed.
  // The body is a flow root (mailFrame.ts), so the margins of its first and last paragraph count too.
  const measure = () => {
    const view = frame.current?.contentWindow;
    const body = frame.current?.contentDocument?.body;
    if (view === null || view === undefined || body === undefined) return;
    const fit = () => {
      setHeight(Math.ceil(body.getBoundingClientRect().height) + 4);
    };
    fit();
    observer.current?.disconnect();
    // The frame's own ResizeObserver: one of the page does not watch elements of another document
    const FrameResizeObserver = (view as Window & typeof globalThis).ResizeObserver;
    const watcher = new FrameResizeObserver(fit);
    watcher.observe(body);
    observer.current = watcher;
  };

  if (html.isPending) {
    return <Loader size="xs" aria-label={t("common.loading")} />;
  }
  if (html.data === undefined || page === undefined) {
    return <MailText text={message.body} />;
  }
  return (
    <>
      {!showRemote && hasRemoteImages(shown ?? "") && (
        <Group gap={6} mb={6}>
          <ImageOff size={14} />
          <Text size="xs" c="dimmed">
            {t("inbox.picturesBlocked")}
          </Text>
          <Anchor
            component="button"
            type="button"
            size="xs"
            onClick={() => {
              setShowRemote(true);
            }}
          >
            {t("inbox.showPictures")}
          </Anchor>
        </Group>
      )}
      <iframe
        ref={frame}
        title={message.subject ?? t("inbox.mailFrame")}
        sandbox="allow-same-origin allow-popups allow-popups-to-escape-sandbox"
        srcDoc={page}
        onLoad={measure}
        style={{ display: "block", width: "100%", height, border: 0, background: "transparent" }}
      />
      {split !== undefined && split.quoted !== "" && (
        <QuoteToggle shown={showQuoted} onToggle={setShowQuoted} />
      )}
    </>
  );
}
