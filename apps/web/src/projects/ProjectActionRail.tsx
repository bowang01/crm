import { Card, Drawer, FileButton, Menu, UnstyledButton } from "@mantine/core";
import { notifications } from "@mantine/notifications";
import {
  ArrowLeftRight,
  CalendarPlus,
  Download,
  History,
  type LucideIcon,
  Mail,
  MessageSquare,
  Paperclip,
  Phone,
  ReceiptText,
  StickyNote,
} from "lucide-react";
import { type ComponentPropsWithRef, useState } from "react";
import { useTranslation } from "react-i18next";
import {
  listActivities,
  useListActivities,
} from "../api/generated/endpoints/activity-controller/activity-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import type { ActivityResponse, ProjectResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { CreateInvoiceModal } from "../invoices/CreateInvoiceModal";
import { useMayCreateInvoices } from "../invoices/useMayCreateInvoices";
import { SendMessageModal } from "../messaging/SendMessageModal";
import { useFormatDateTime } from "../shared/format";
import { ActivityModal } from "../work/ActivityModal";
import { toCsv } from "../work/csv";
import { MeetingModal } from "../work/MeetingModal";
import { ActivityPanel } from "../work/RecordWork";
import { useUploadFiles } from "../work/useUploadFiles";
import { HandOverProjectModal } from "./HandOverProjectModal";
import classes from "./ProjectActionRail.module.css";

type Dialog =
  "email" | "sms" | "call" | "note" | "meeting" | "invoice" | "handOver" | "activity" | undefined;

const PAGE_SIZE = 100;

function RailButton({
  icon: Icon,
  label,
  ...rest
}: { icon: LucideIcon; label: string } & ComponentPropsWithRef<"button">) {
  return (
    <UnstyledButton className={classes.button} {...rest}>
      <Icon size={20} aria-hidden />
      {label}
    </UnstyledButton>
  );
}

/** What can be done for a project, always in reach beside its page. Quotes are made on the lead. */
export function ProjectActionRail({ project }: { project: ProjectResponse }) {
  const { t } = useTranslation();
  const subject = { projectId: project.id };
  const [dialog, setDialog] = useState<Dialog>();
  const role = useGetSession().data?.currentTenant?.role;
  const mayHandOver = role !== undefined && (role.admin || role.handOverScope !== "NONE");
  const mayInvoice = useMayCreateInvoices();
  const { upload, uploading } = useUploadFiles(subject);
  const activities = useListActivities({ ...subject, pageSize: PAGE_SIZE });
  const downloadActivity = useDownloadActivity(project);
  const open = (next: Dialog) => () => {
    setDialog(next);
  };
  const close = open(undefined);

  return (
    <Card
      component="aside"
      withBorder
      padding={6}
      className={classes.rail}
      aria-label={t("rail.title")}
    >
      <RailButton icon={Mail} label={t("rail.email")} onClick={open("email")} />
      <RailButton icon={MessageSquare} label={t("rail.sms")} onClick={open("sms")} />
      <RailButton icon={Phone} label={t("rail.call")} onClick={open("call")} />
      <RailButton icon={StickyNote} label={t("rail.note")} onClick={open("note")} />
      <RailButton icon={CalendarPlus} label={t("rail.meeting")} onClick={open("meeting")} />
      {mayInvoice && (
        <RailButton icon={ReceiptText} label={t("rail.invoice")} onClick={open("invoice")} />
      )}
      {mayHandOver && (
        <RailButton icon={ArrowLeftRight} label={t("rail.handOver")} onClick={open("handOver")} />
      )}
      <FileButton
        multiple
        onChange={(chosen) => {
          void upload(chosen);
        }}
      >
        {(button) => (
          <RailButton
            icon={Paperclip}
            label={t("rail.file")}
            disabled={uploading}
            onClick={button.onClick}
          />
        )}
      </FileButton>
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

      {dialog === "email" && <SendMessageModal subject={subject} channel="EMAIL" onClose={close} />}
      {dialog === "sms" && <SendMessageModal subject={subject} channel="SMS" onClose={close} />}
      {dialog === "call" && <ActivityModal subject={subject} newType="CALL" onClose={close} />}
      {dialog === "note" && <ActivityModal subject={subject} newType="NOTE" onClose={close} />}
      {dialog === "meeting" && <MeetingModal subject={subject} onClose={close} />}
      {dialog === "invoice" && <CreateInvoiceModal project={project} onClose={close} />}
      {dialog === "handOver" && <HandOverProjectModal project={project} onClose={close} />}
      <Drawer
        opened={dialog === "activity"}
        onClose={close}
        position="right"
        size="lg"
        title={project.name}
      >
        <ActivityPanel subject={subject} />
      </Drawer>
    </Card>
  );
}

/** Saves all activity of a project as a CSV file, also what the page does not show. */
function useDownloadActivity(project: ProjectResponse): () => Promise<void> {
  const { t } = useTranslation();
  const formatDateTime = useFormatDateTime();
  return async () => {
    try {
      const items: ActivityResponse[] = [];
      for (let page = 1; ; page += 1) {
        const answer = await listActivities({ projectId: project.id, page, pageSize: PAGE_SIZE });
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
      link.download = `${project.name}.csv`;
      link.click();
      URL.revokeObjectURL(url);
    } catch (error) {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    }
  };
}
