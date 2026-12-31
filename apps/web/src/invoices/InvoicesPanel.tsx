import { Alert, Anchor, Button, Card, Group, Loader, Stack, Text, Title } from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  useListInvoices,
  useRetryInvoice,
  useSyncInvoices,
} from "../api/generated/endpoints/invoice-controller/invoice-controller";
import { type InvoiceResponse, Permission } from "../api/generated/model";
import { useMay } from "../shared/permissions/useMay";
import { apiErrorKey } from "../api/http";
import { useFormatDay, useFormatMoney } from "../shared/format";
import { refreshInvoices } from "./invoiceCache";
import { InvoiceActions } from "./InvoiceActions";
import { InvoiceDocumentModal } from "./InvoiceDocumentModal";
import { InvoiceStatusBadge } from "./InvoiceStatusBadge";
import { hasAmountDue } from "./statusChanges";

const FAILURE_CODES = [
  "RECONNECT_NEEDED",
  "NOT_CONNECTED",
  "REJECTED",
  "UNAVAILABLE",
  "INTERNAL_ERROR",
] as const;

/** The invoice code of a failure, when the page has a text for it. */
function failureKey(code: string | undefined): (typeof FAILURE_CODES)[number] | undefined {
  return FAILURE_CODES.find((known) => known === code);
}

/** Why an invoice was not made, and the way to try again for whoever may. */
function InvoiceFailure({
  code,
  onRetry,
}: {
  code: string | undefined;
  onRetry: (() => void) | undefined;
}) {
  const { t } = useTranslation();
  const known = failureKey(code);
  return (
    <Group gap="xs">
      <Text size="xs" c="red">
        {t("invoice.failed")}
        {known !== undefined && ` (${t(`invoice.failure.${known}`)})`}
      </Text>
      {onRetry !== undefined && (
        <Anchor component="button" type="button" size="xs" onClick={onRetry}>
          {t("invoice.retry")}
        </Anchor>
      )}
    </Group>
  );
}

/** The invoices made from a project, in Xero or in the CRM (docs/adr/0009, 0014). ProjectActionRail has the button to make one. */
export function InvoicesPanel({
  project,
}: {
  project: { id: string; name: string; customer?: { name: string } };
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const mayCreate = useMay()(Permission.CREATE_INVOICES);
  const [shown, setShown] = useState<InvoiceResponse>();
  const invoices = useListInvoices(
    { projectId: project.id, pageSize: 100 },
    {
      query: {
        // Xero makes an invoice in the background: look again until it has answered
        refetchInterval: ({ state }) =>
          state.data?.items.some((invoice) => invoice.status === "CREATING") ? 3000 : false,
      },
    },
  );
  const onError = (error: unknown) => {
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
  };
  const retry = useRetryInvoice({
    mutation: {
      onSuccess: () => {
        void refreshInvoices(queryClient);
      },
      onError,
    },
  });
  const sync = useSyncInvoices({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("invoice.syncQueued") });
        // Xero answers in the background, so look again shortly
        setTimeout(() => void refreshInvoices(queryClient), 5000);
      },
      onError,
    },
  });
  const items = invoices.data?.items ?? [];
  if (!mayCreate && items.length === 0 && !invoices.isPending) {
    return null;
  }

  return (
    <Card withBorder padding="lg">
      <Group justify="space-between" mb="sm">
        <Title order={4}>{t("invoice.title")}</Title>
        {mayCreate &&
          items.some(
            (invoice) =>
              invoice.source === "XERO" && invoice.status !== "PAID" && invoice.status !== "FAILED",
          ) && (
            <Button
              size="xs"
              variant="default"
              loading={sync.isPending}
              onClick={() => {
                sync.mutate();
              }}
            >
              {t("invoice.refresh")}
            </Button>
          )}
      </Group>
      {invoices.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : invoices.isError ? (
        <Alert color="red">{t(apiErrorKey(invoices.error))}</Alert>
      ) : items.length === 0 ? (
        <Text size="sm" c="dimmed">
          {t("invoice.empty")}
        </Text>
      ) : (
        <Stack gap="sm">
          {items.map((invoice) => (
            <Group key={invoice.id} justify="space-between" align="flex-start" wrap="nowrap">
              <div>
                <Group gap="xs">
                  <Anchor
                    component="button"
                    type="button"
                    size="sm"
                    fw={500}
                    onClick={() => {
                      setShown(invoice);
                    }}
                  >
                    {invoice.invoiceNumber ??
                      t(
                        invoice.source === "CRM"
                          ? "invoice.withoutNumber"
                          : "invoice.numberPending",
                      )}
                  </Anchor>
                  <InvoiceStatusBadge invoice={invoice} />
                </Group>
                <Text size="xs" c="dimmed">
                  {[
                    t("invoice.due", { date: formatDay(invoice.dueDate) }),
                    invoice.sharePercent !== 100
                      ? t("invoice.shareOf", { percent: invoice.sharePercent })
                      : undefined,
                  ]
                    .filter((part) => part !== undefined)
                    .join(" · ")}
                </Text>
                {invoice.status === "FAILED" && (
                  <InvoiceFailure
                    code={invoice.errorCode}
                    onRetry={
                      mayCreate
                        ? () => {
                            retry.mutate({ id: invoice.id });
                          }
                        : undefined
                    }
                  />
                )}
                {invoice.source === "XERO" &&
                  invoice.sourceInvoiceId !== undefined &&
                  !invoice.sourceInvoiceId.startsWith("li-") && (
                    <Anchor
                      href={`https://go.xero.com/AccountsReceivable/View.aspx?InvoiceID=${invoice.sourceInvoiceId}`}
                      target="_blank"
                      rel="noreferrer"
                      size="xs"
                    >
                      {t("invoice.openInXero")}
                    </Anchor>
                  )}
              </div>
              <div style={{ textAlign: "right" }}>
                <Text size="sm" fw={500}>
                  {formatMoney(invoice.totalInclGst)}
                </Text>
                {hasAmountDue(invoice) && (
                  <Text size="xs" c={invoice.overdue ? "red" : "dimmed"}>
                    {t("invoice.amountDue", { amount: formatMoney(invoice.amountDue) })}
                  </Text>
                )}
                <InvoiceActions invoice={invoice} project={project} />
              </div>
            </Group>
          ))}
        </Stack>
      )}
      {shown !== undefined && (
        <InvoiceDocumentModal
          invoice={shown}
          onClose={() => {
            setShown(undefined);
          }}
        />
      )}
    </Card>
  );
}
