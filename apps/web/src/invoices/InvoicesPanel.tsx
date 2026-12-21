import {
  Alert,
  Anchor,
  Badge,
  Button,
  Card,
  Group,
  Loader,
  Stack,
  Text,
  Title,
} from "@mantine/core";
import { useDisclosure } from "@mantine/hooks";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import {
  useListInvoices,
  useRetryInvoice,
  useSyncInvoices,
} from "../api/generated/endpoints/invoice-controller/invoice-controller";
import type { InvoiceResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDay, useFormatMoney } from "../shared/format";
import { CreateInvoiceModal } from "./CreateInvoiceModal";
import { refreshInvoices } from "./invoiceCache";
import { useMayCreateInvoices } from "./useMayCreateInvoices";

const STATUS_COLORS: Record<InvoiceResponse["status"], string> = {
  CREATING: "gray",
  FAILED: "red",
  DRAFT: "gray",
  SUBMITTED: "blue",
  AUTHORISED: "blue",
  PAID: "green",
  VOIDED: "gray",
  DELETED: "gray",
};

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

/** The invoices made in Xero from a project (docs/adr/0009), with the button to make another. */
export function InvoicesPanel({ projectId }: { projectId: string }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const mayCreate = useMayCreateInvoices();
  const [creating, { open, close }] = useDisclosure();
  const invoices = useListInvoices({ projectId, pageSize: 100 });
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
    <Card withBorder radius="md" padding="lg">
      <Group justify="space-between" mb="sm">
        <Title order={4}>{t("invoice.title")}</Title>
        {mayCreate && (
          <Group gap="xs">
            {items.some((invoice) => invoice.status !== "PAID" && invoice.status !== "FAILED") && (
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
            <Button size="xs" onClick={open}>
              {t("invoice.create")}
            </Button>
          </Group>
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
                  <Text size="sm" fw={500}>
                    {invoice.invoiceNumber ?? t("invoice.numberPending")}
                  </Text>
                  <Badge size="xs" variant="light" color={STATUS_COLORS[invoice.status]}>
                    {t(`invoice.status.${invoice.status}`)}
                  </Badge>
                  {invoice.overdue && (
                    <Badge size="xs" color="red">
                      {t("invoice.overdue")}
                    </Badge>
                  )}
                </Group>
                <Text size="xs" c="dimmed">
                  {[
                    t("invoice.due", { date: formatDay(invoice.dueDate) }),
                    invoice.sharePercent < 100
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
                {invoice.xeroInvoiceId !== undefined &&
                  !invoice.xeroInvoiceId.startsWith("li-") && (
                    <Anchor
                      href={`https://go.xero.com/AccountsReceivable/View.aspx?InvoiceID=${invoice.xeroInvoiceId}`}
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
                {invoice.status !== "CREATING" &&
                  invoice.status !== "FAILED" &&
                  invoice.amountDue > 0 && (
                    <Text size="xs" c={invoice.overdue ? "red" : "dimmed"}>
                      {t("invoice.amountDue", { amount: formatMoney(invoice.amountDue) })}
                    </Text>
                  )}
              </div>
            </Group>
          ))}
        </Stack>
      )}
      {mayCreate && <CreateInvoiceModal projectId={projectId} opened={creating} onClose={close} />}
    </Card>
  );
}
