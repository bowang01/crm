import { Alert, Button, Group, Loader, Modal, Stack, Table, Text } from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import {
  useGetInvoiceDocument,
  useRemoveInvoicePayment,
} from "../api/generated/endpoints/invoice-controller/invoice-controller";
import {
  type InvoiceDocumentPayment,
  type InvoiceDocumentResponse,
  type InvoiceResponse,
  Permission,
} from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDay, useFormatMoney, useFormatUnitPrice } from "../shared/format";
import { useMay } from "../shared/permissions/useMay";
import { refreshInvoices } from "./invoiceCache";
import { InvoiceFields, InvoiceTable, TotalRow } from "./InvoicePaper";

/**
 * One invoice, laid out like in Xero. One in Xero is read from there, so later changes in Xero show too; one made in
 * the CRM also shows its payments.
 */
export function InvoiceDocumentModal({
  invoice,
  onClose,
}: {
  invoice: InvoiceResponse;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const document = useGetInvoiceDocument(invoice.id);
  const inXero = invoice.source === "XERO";
  const made = inXero && invoice.status !== "CREATING" && invoice.status !== "FAILED";
  return (
    <Modal
      opened
      onClose={onClose}
      size="min(1400px, 96vw)"
      title={invoice.invoiceNumber ?? t(inXero ? "invoice.numberPending" : "invoice.withoutNumber")}
    >
      {document.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : document.isError ? (
        <Alert color="red">{t(apiErrorKey(document.error))}</Alert>
      ) : (
        <Stack gap="md">
          {made && !document.data.fromXero && (
            <Alert color="yellow">{t("invoice.notFromXero")}</Alert>
          )}
          <Content document={document.data} />
          {document.data.payments.length > 0 && (
            <Payments invoiceId={invoice.id} payments={document.data.payments} />
          )}
        </Stack>
      )}
    </Modal>
  );
}

/** The payments on an invoice made in the CRM. One recorded by mistake can be removed. */
function Payments({
  invoiceId,
  payments,
}: {
  invoiceId: string;
  payments: InvoiceDocumentPayment[];
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatDay = useFormatDay();
  const formatMoney = useFormatMoney();
  const mayRemove = useMay()(Permission.RECORD_PAYMENTS);
  const remove = useRemoveInvoicePayment({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("invoice.own.paymentRemoved") });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
      onSettled: () => refreshInvoices(queryClient),
    },
  });
  return (
    <div>
      <Text fw={600} size="sm" mb="xs">
        {t("invoice.own.payments")}
      </Text>
      <Stack gap={4}>
        {payments.map((payment) => (
          <Group key={payment.id} gap="sm">
            <Text size="sm">{formatDay(payment.date)}</Text>
            <Text size="sm" fw={500}>
              {formatMoney(payment.amount)}
            </Text>
            {payment.reference !== undefined && (
              <Text size="sm" c="dimmed">
                {payment.reference}
              </Text>
            )}
            {mayRemove && (
              <Button
                size="compact-xs"
                variant="subtle"
                color="red"
                disabled={remove.isPending}
                onClick={() => {
                  modals.openConfirmModal({
                    title: t("invoice.own.paymentRemoveTitle"),
                    children: (
                      <Text size="sm">
                        {t("invoice.own.paymentRemoveText", {
                          amount: formatMoney(payment.amount),
                        })}
                      </Text>
                    ),
                    labels: { confirm: t("invoice.own.paymentRemove"), cancel: t("common.cancel") },
                    confirmProps: { color: "red" },
                    onConfirm: () => {
                      remove.mutate({ id: invoiceId, paymentId: payment.id });
                    },
                  });
                }}
              >
                {t("invoice.own.paymentRemove")}
              </Button>
            )}
          </Group>
        ))}
      </Stack>
    </div>
  );
}

function Field({ label, value }: { label: string; value: string | undefined }) {
  return (
    <div>
      <Text size="xs" c="dimmed">
        {label}
      </Text>
      <Text size="sm">{value ?? "–"}</Text>
    </div>
  );
}

function Content({ document }: { document: InvoiceDocumentResponse }) {
  const { t } = useTranslation();
  const formatDay = useFormatDay();
  const formatMoney = useFormatMoney();
  const formatUnitPrice = useFormatUnitPrice();
  const shows = (field: InvoiceDocumentResponse["hiddenFields"][number]) =>
    !document.hiddenFields.includes(field);
  const tracking = [
    ...new Set(document.lines.flatMap((line) => line.tracking.map((chosen) => chosen.category))),
  ];
  return (
    <>
      <InvoiceFields>
        <Field label={t("invoice.contact")} value={document.contactName} />
        <Field label={t("invoice.issueDate")} value={formatDay(document.issueDate)} />
        <Field label={t("invoice.dueDate")} value={formatDay(document.dueDate)} />
        <Field label={t("invoice.number")} value={document.invoiceNumber} />
        {shows("REFERENCE") && <Field label={t("invoice.reference")} value={document.reference} />}
        {shows("BRANDING_THEME") && (
          <Field label={t("invoice.brandingTheme")} value={document.brandingTheme} />
        )}
        <Field label={t("invoice.currency")} value={document.currency} />
        <Field label={t("invoice.tax")} value={t(`invoice.taxMode.${document.taxMode}`)} />
      </InvoiceFields>
      <InvoiceTable hidden={document.hiddenFields} tracking={tracking} currency={document.currency}>
        {document.lines.map((line, index) => (
          <Table.Tr key={index}>
            {shows("ITEM") && <Table.Td>{line.itemCode}</Table.Td>}
            <Table.Td style={{ whiteSpace: "pre-wrap" }}>{line.description}</Table.Td>
            <Table.Td ta="right">{line.quantity}</Table.Td>
            <Table.Td ta="right">
              {line.unitPrice !== undefined && formatUnitPrice(line.unitPrice)}
            </Table.Td>
            {shows("DISCOUNT") && (
              <Table.Td ta="right">
                {line.discountPercent > 0 && `${String(line.discountPercent)}%`}
              </Table.Td>
            )}
            {shows("ACCOUNT") && <Table.Td>{line.account}</Table.Td>}
            {shows("TAX_RATE") && <Table.Td>{line.taxRate}</Table.Td>}
            {shows("TAX_AMOUNT") && <Table.Td ta="right">{formatMoney(line.taxAmount)}</Table.Td>}
            {shows("TRACKING") &&
              tracking.map((name) => (
                <Table.Td key={name}>
                  {line.tracking.find((chosen) => chosen.category === name)?.option}
                </Table.Td>
              ))}
            <Table.Td ta="right">{formatMoney(line.amount)}</Table.Td>
          </Table.Tr>
        ))}
      </InvoiceTable>
      <Stack gap={6} align="flex-end">
        <TotalRow label={t("invoice.subtotal")} amount={document.subtotalExclGst} />
        <TotalRow label={t("invoice.totalGst")} amount={document.gstAmount} />
        <TotalRow label={t("invoice.total")} amount={document.totalInclGst} strong />
        {document.amountPaid > 0 && (
          <>
            <TotalRow label={t("invoice.paid")} amount={document.amountPaid} />
            <TotalRow label={t("invoice.stillDue")} amount={document.amountDue} strong />
          </>
        )}
      </Stack>
    </>
  );
}
