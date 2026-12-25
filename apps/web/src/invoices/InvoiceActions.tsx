import { ActionIcon, Button, Group, Menu, Text } from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { EllipsisVertical } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getGetInvoicePdfUrl,
  useChangeInvoiceStatus,
  useRefreshInvoice,
} from "../api/generated/endpoints/invoice-controller/invoice-controller";
import type { InvoiceResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { SendMessageModal } from "../messaging/SendMessageModal";
import { useFormatDay, useFormatMoney } from "../shared/format";
import { EditInvoiceModal } from "./CreateInvoiceModal";
import { type StatusChange, statusChanges } from "./statusChanges";
import { refreshInvoices } from "./invoiceCache";
import { RecordPaymentModal } from "./RecordPaymentModal";
import { useMayCreateInvoices } from "./useMayCreateInvoices";
import { useMayRecordPayments } from "./useMayRecordPayments";

/** Changes that cannot be taken back, so the member is asked first. */
const ASKS_FIRST = ["AUTHORISED", "VOIDED", "DELETED"] as const;

function asksFirst(change: StatusChange): change is (typeof ASKS_FIRST)[number] {
  return ASKS_FIRST.some((asked) => asked === change);
}

/** What the member can do with an invoice now: the next step as a button, the rest in a menu. */
export function InvoiceActions({
  invoice,
  project,
}: {
  invoice: InvoiceResponse;
  /** Left out when the project was deleted: then the invoice cannot be changed or emailed. */
  project?: { id: string; name: string; customer?: { name: string } } | undefined;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const mayChange = useMayCreateInvoices();
  const mayRecordPayments = useMayRecordPayments();
  const [dialog, setDialog] = useState<"pay" | "edit" | "email">();
  const own = invoice.source === "CRM";
  const close = () => {
    setDialog(undefined);
  };
  const change = useChangeInvoiceStatus({
    mutation: {
      onSuccess: (saved) => {
        notifications.show({
          color: "green",
          message: t("invoice.changed", { status: t(`invoice.status.${saved.status}`) }),
        });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
      // Also after an error: the invoice may stand differently in Xero by now
      onSettled: () => refreshInvoices(queryClient),
    },
  });
  const refresh = useRefreshInvoice({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("invoice.refreshedOne") });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
      onSettled: () => refreshInvoices(queryClient),
    },
  });
  const changes = mayChange ? statusChanges(invoice) : [];
  // Asks Xero now instead of waiting for the next sync (docs/adr/0015)
  const refreshable =
    mayChange && invoice.source === "XERO" && invoice.sourceInvoiceId !== undefined;
  const busy = change.isPending || refresh.isPending;
  const others = changes.filter((to) => to !== "AUTHORISED");
  const payable = mayRecordPayments && invoice.status === "AUTHORISED" && invoice.amountDue > 0;
  const mayEdit = own && mayChange && project !== undefined && invoice.status === "DRAFT";
  const mayEmail =
    own && project !== undefined && (invoice.status === "AUTHORISED" || invoice.status === "PAID");
  const hasPdf = own && invoice.status !== "DELETED";
  if (changes.length === 0 && !payable && !hasPdf && !refreshable) {
    return null;
  }

  const send = (to: StatusChange) => {
    change.mutate({
      id: invoice.id,
      data: {
        from: invoice.status,
        to,
        totalInclGst: invoice.totalInclGst,
        version: invoice.version,
      },
    });
  };
  const start = (to: StatusChange) => {
    if (!asksFirst(to)) {
      send(to);
      return;
    }
    modals.openConfirmModal({
      title: t(`invoice.ask.${to}.title`),
      children: (
        <Text size="sm">
          {t(own ? `invoice.own.ask.${to}` : `invoice.ask.${to}.text`, {
            number: invoice.invoiceNumber ?? t("invoice.withoutNumber"),
            total: formatMoney(invoice.totalInclGst),
          })}
        </Text>
      ),
      labels: { confirm: t(`invoice.changeTo.${to}`), cancel: t("common.cancel") },
      ...(to === "AUTHORISED" ? {} : { confirmProps: { color: "red" } }),
      onConfirm: () => {
        send(to);
      },
    });
  };

  return (
    <Group gap={4} wrap="nowrap" justify="flex-end">
      {changes.includes("AUTHORISED") && (
        <Button
          size="compact-xs"
          variant="light"
          loading={change.isPending}
          onClick={() => {
            start("AUTHORISED");
          }}
        >
          {t("invoice.changeTo.AUTHORISED")}
        </Button>
      )}
      {payable && (
        <Button
          size="compact-xs"
          variant="light"
          disabled={busy}
          onClick={() => {
            setDialog("pay");
          }}
        >
          {t("invoice.payment.record")}
        </Button>
      )}
      {(others.length > 0 || hasPdf || refreshable) && (
        <Menu position="bottom-end">
          <Menu.Target>
            <ActionIcon
              size="sm"
              variant="subtle"
              color="gray"
              disabled={busy}
              aria-label={t("invoice.more")}
            >
              <EllipsisVertical size={16} />
            </ActionIcon>
          </Menu.Target>
          <Menu.Dropdown>
            {mayEdit && (
              <Menu.Item
                onClick={() => {
                  setDialog("edit");
                }}
              >
                {t("invoice.own.edit")}
              </Menu.Item>
            )}
            {mayEmail && (
              <Menu.Item
                onClick={() => {
                  setDialog("email");
                }}
              >
                {t("invoice.own.email")}
              </Menu.Item>
            )}
            {refreshable && (
              <Menu.Item
                onClick={() => {
                  refresh.mutate({ id: invoice.id });
                }}
              >
                {t("invoice.refreshOne")}
              </Menu.Item>
            )}
            {hasPdf && (
              <Menu.Item component="a" href={getGetInvoicePdfUrl(invoice.id)} download>
                {t("invoice.own.pdf")}
              </Menu.Item>
            )}
            {others.map((to) => (
              <Menu.Item
                key={to}
                {...(asksFirst(to) ? { color: "red" } : {})}
                onClick={() => {
                  start(to);
                }}
              >
                {t(`invoice.changeTo.${to}`)}
              </Menu.Item>
            ))}
          </Menu.Dropdown>
        </Menu>
      )}
      {dialog === "pay" && <RecordPaymentModal invoice={invoice} onClose={close} />}
      {dialog === "edit" && project !== undefined && (
        <EditInvoiceModal invoice={invoice} project={project} onClose={close} />
      )}
      {dialog === "email" && project !== undefined && (
        <SendMessageModal
          subject={{ projectId: project.id }}
          channel="EMAIL"
          invoice={{
            id: invoice.id,
            number: invoice.invoiceNumber ?? "",
            total: formatMoney(invoice.totalInclGst),
            due: formatDay(invoice.dueDate),
          }}
          onClose={close}
        />
      )}
    </Group>
  );
}
