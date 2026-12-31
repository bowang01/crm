import { Card, Drawer, Menu, Stack, UnstyledButton } from "@mantine/core";
import { notifications } from "@mantine/notifications";
import {
  CalendarPlus,
  Download,
  History,
  type LucideIcon,
  Mail,
  MessageSquare,
  Phone,
  StickyNote,
} from "lucide-react";
import { type ComponentPropsWithRef, type ReactNode, useState } from "react";
import { useTranslation } from "react-i18next";
import {
  listActivities,
  useListActivities,
} from "../api/generated/endpoints/activity-controller/activity-controller";
import type { ActivityResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { MessagesPanel } from "../messaging/MessagesPanel";
import { SendMessageModal } from "../messaging/SendMessageModal";
import { useFormatDateTime } from "../shared/format";
import { FormPanelKindProvider } from "../shared/ui/FormPanel";
import { ActivityModal } from "./ActivityModal";
import { toCsv } from "./csv";
import { MeetingModal } from "./MeetingModal";
import classes from "./RecordActionRail.module.css";
import { ActivityTabs } from "./ActivityTabs";
import type { WorkSubject } from "./workCache";

type Dialog = "email" | "sms" | "call" | "note" | "meeting" | "activity" | undefined;

const PAGE_SIZE = 100;

/**
 * One button of the rail. The class names are merged, because a menu or file button that wraps it passes its own
 * className (Mantine's Menu.Target always does), which would otherwise replace the rail's look.
 */
export function RailButton({
  icon: Icon,
  label,
  className,
  ...rest
}: { icon: LucideIcon; label: string } & ComponentPropsWithRef<"button">) {
  return (
    <UnstyledButton className={[classes.button, className].filter(Boolean).join(" ")} {...rest}>
      <Icon size={20} aria-hidden />
      {label}
    </UnstyledButton>
  );
}

/**
 * What can be done for a lead or project, always in reach beside its page. The record's own actions (a quote,
 * an invoice, a hand-over) come as children, after the meeting. The activity drawer also lists the messages
 * sent, with their delivery state, so the page itself needs no activity or messages card.
 */
export function RecordActionRail(props: {
  subject: WorkSubject;
  /** The record's name: the drawer's title and the CSV file name. */
  name: string;
  /** The rail's accessible name, e.g. "Lead actions". */
  label: string;
  children?: ReactNode;
}) {
  const { t } = useTranslation();
  const { subject } = props;
  const [dialog, setDialog] = useState<Dialog>();
  const activities = useListActivities({ ...subject, pageSize: PAGE_SIZE });
  const downloadActivity = useDownloadActivity(subject, props.name);
  const open = (next: Dialog) => () => {
    setDialog(next);
  };
  const close = open(undefined);

  return (
    // The rail's forms, the record's own ones (children) too, open from the side like the activity drawer
    <FormPanelKindProvider kind="drawer">
      <Card
        component="aside"
        withBorder
        padding={6}
        className={classes.rail}
        aria-label={props.label}
      >
        <RailButton icon={Mail} label={t("rail.email")} onClick={open("email")} />
        <RailButton icon={MessageSquare} label={t("rail.sms")} onClick={open("sms")} />
        <RailButton icon={Phone} label={t("rail.call")} onClick={open("call")} />
        <RailButton icon={StickyNote} label={t("rail.note")} onClick={open("note")} />
        <RailButton icon={CalendarPlus} label={t("rail.meeting")} onClick={open("meeting")} />
        {props.children}
        <RailButton
          icon={History}
          label={
            activities.data === undefined
              ? t("activity.title")
              : t("rail.activity", { total: activities.data.total })
          }
          onClick={open("activity")}
        />
        <Menu position="left-start">
          <Menu.Target>
            <RailButton icon={Download} label={t("rail.download")} />
          </Menu.Target>
          <Menu.Dropdown>
            <Menu.Item
              onClick={() => {
                window.print();
              }}
            >
              {t("rail.pdf")}
            </Menu.Item>
            <Menu.Item onClick={() => void downloadActivity()}>{t("rail.csv")}</Menu.Item>
          </Menu.Dropdown>
        </Menu>

        {dialog === "email" && (
          <SendMessageModal subject={subject} channel="EMAIL" onClose={close} />
        )}
        {dialog === "sms" && <SendMessageModal subject={subject} channel="SMS" onClose={close} />}
        {dialog === "call" && <ActivityModal subject={subject} newType="CALL" onClose={close} />}
        {dialog === "note" && <ActivityModal subject={subject} newType="NOTE" onClose={close} />}
        {dialog === "meeting" && <MeetingModal subject={subject} onClose={close} />}
        <Drawer
          opened={dialog === "activity"}
          onClose={close}
          position="right"
          size="lg"
          title={props.name}
        >
          {/* Editing an activity from here opens a dialog over the drawer */}
          <FormPanelKindProvider kind="modal">
            <Stack gap="md">
              <ActivityTabs subject={subject} />
              <MessagesPanel subject={subject} readOnly />
            </Stack>
          </FormPanelKindProvider>
        </Drawer>
      </Card>
    </FormPanelKindProvider>
  );
}

/** Saves all activity of a record as a CSV file, also what the page does not show. */
function useDownloadActivity(subject: WorkSubject, name: string): () => Promise<void> {
  const { t } = useTranslation();
  const formatDateTime = useFormatDateTime();
  return async () => {
    try {
      const items: ActivityResponse[] = [];
      for (let page = 1; ; page += 1) {
        const answer = await listActivities({ ...subject, page, pageSize: PAGE_SIZE });
        items.push(...answer.items);
        if (answer.items.length === 0 || items.length >= answer.total) break;
      }
      const csv = toCsv([
        [t("rail.when"), t("activity.type"), t("rail.who"), t("activity.content")],
        ...items.map((activity) => [
          formatDateTime(activity.occurredAt),
          t(`activity.types.${activity.type}`),
          activity.owner?.name ?? "",
          activity.content,
        ]),
      ]);
      const url = URL.createObjectURL(new Blob([csv], { type: "text/csv" }));
      const link = document.createElement("a");
      link.href = url;
      link.download = `${name}.csv`;
      link.click();
      URL.revokeObjectURL(url);
    } catch (error) {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    }
  };
}
