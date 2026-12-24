import {
  Alert,
  Anchor,
  Button,
  Group,
  Loader,
  Modal,
  NumberInput,
  Select,
  Stack,
  Text,
  TextInput,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { type ReactNode, useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getGetInvoicePaymentFormQueryKey,
  getInvoicePaymentForm,
  useGetInvoicePaymentForm,
  useRecordInvoicePayment,
} from "../api/generated/endpoints/invoice-controller/invoice-controller";
import type { InvoicePaymentFormResponse, InvoiceResponse } from "../api/generated/model";
import { ApiError, apiErrorKey } from "../api/http";
import { DateField } from "../shared/DateField";
import { useFormatMoney } from "../shared/format";
import { refreshInvoices } from "./invoiceCache";

interface Props {
  invoice: InvoiceResponse;
  onClose: () => void;
}

/**
 * Records money the customer has paid. An invoice in Xero gets it there, on the chosen bank account (docs/adr/0009);
 * one made in the CRM keeps it here (docs/adr/0014).
 */
export function RecordPaymentModal({ invoice, onClose }: Props) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const form = useGetInvoicePaymentForm(invoice.id);
  const [refreshing, setRefreshing] = useState(false);
  const refresh = async () => {
    setRefreshing(true);
    try {
      queryClient.setQueryData(
        getGetInvoicePaymentFormQueryKey(invoice.id),
        await getInvoicePaymentForm(invoice.id, { refresh: true }),
      );
    } catch (error) {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    } finally {
      setRefreshing(false);
    }
  };
  const reload = (
    <Anchor
      component="button"
      type="button"
      size="xs"
      disabled={refreshing}
      onClick={() => void refresh()}
    >
      {t("invoice.payment.reload")}
    </Anchor>
  );
  return (
    <Modal
      opened
      onClose={onClose}
      title={t("invoice.payment.title", {
        number: invoice.invoiceNumber ?? t("invoice.withoutNumber"),
      })}
    >
      {form.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : form.data === undefined ? (
        <Alert color="red">{t(apiErrorKey(form.error))}</Alert>
      ) : form.data.accountNeeded && form.data.accounts.length === 0 ? (
        <Alert color="yellow">
          {t(
            form.data.problem === undefined
              ? "invoice.payment.noAccounts"
              : form.data.problem === "UNAVAILABLE"
                ? "errors.XERO_UNAVAILABLE"
                : "errors.XERO_RECONNECT_NEEDED",
          )}
          <div>{reload}</div>
        </Alert>
      ) : (
        <PaymentForm invoice={invoice} options={form.data} onClose={onClose} reload={reload} />
      )}
    </Modal>
  );
}

function PaymentForm({
  invoice,
  options,
  onClose,
  reload,
}: Props & { options: InvoicePaymentFormResponse; reload: ReactNode }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatMoney = useFormatMoney();
  const [sent, setSent] = useState<{ content: string; requestId: string }>();
  // What the member saw when the form opened. A later change in Xero makes the server refuse, not guess
  const [amountDue] = useState(invoice.amountDue);
  const form = useForm<{
    amount: number | string;
    date: string | null;
    accountId: string | null;
    reference: string;
  }>({
    initialValues: {
      amount: amountDue,
      date: options.today,
      accountId: options.accounts.length === 1 ? (options.accounts[0]?.id ?? null) : null,
      reference: "",
    },
    validate: {
      amount: (value) =>
        value === "" || !(Number(value) > 0)
          ? t("invoice.payment.amountRequired")
          : Number(value) > amountDue
            ? t("invoice.payment.tooMuch", { amount: formatMoney(amountDue) })
            : null,
      date: (value) => (value === null ? t("invoice.dateRequired") : null),
      accountId: (value) =>
        value === null && options.accountNeeded ? t("invoice.payment.accountRequired") : null,
    },
  });
  const record = useRecordInvoicePayment({
    mutation: {
      onSuccess: (saved) => {
        notifications.show({
          color: "green",
          message:
            saved.status === "PAID"
              ? t("invoice.payment.paidInFull")
              : t("invoice.payment.recorded", { amount: formatMoney(saved.amountDue) }),
        });
        onClose();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
        if (error instanceof ApiError && error.code === "INVOICE_CHANGED") {
          onClose();
        }
      },
      onSettled: () => refreshInvoices(queryClient),
    },
  });

  const submit = form.onSubmit((values) => {
    const { date, accountId } = values;
    if (date === null) return;
    const reference = values.reference.trim();
    const payment = {
      ...(accountId === null ? {} : { accountId }),
      date,
      amount: Number(values.amount),
      amountDue,
      ...(reference === "" ? {} : { reference }),
    };
    modals.openConfirmModal({
      title: t("invoice.payment.askTitle"),
      children: (
        <Text size="sm">
          {t(options.accountNeeded ? "invoice.payment.askText" : "invoice.own.paymentAsk", {
            amount: formatMoney(payment.amount),
            account: options.accounts.find((account) => account.id === accountId)?.name ?? "",
          })}
        </Text>
      ),
      labels: { confirm: t("invoice.payment.record"), cancel: t("common.cancel") },
      onConfirm: () => {
        // The same payment sent again keeps its id, so Xero never books it twice
        const content = JSON.stringify(payment);
        const request =
          sent?.content === content ? sent : { content, requestId: crypto.randomUUID() };
        setSent(request);
        record.mutate({ id: invoice.id, data: { requestId: request.requestId, ...payment } });
      },
    });
  });

  return (
    <form onSubmit={submit} noValidate>
      <Stack gap="md">
        <Text size="sm" c="dimmed">
          {t(options.accountNeeded ? "invoice.payment.hint" : "invoice.own.paymentHint")}
        </Text>
        <NumberInput
          label={t("invoice.payment.amount")}
          description={t("invoice.amountDue", { amount: formatMoney(amountDue) })}
          withAsterisk
          hideControls
          decimalScale={2}
          allowNegative={false}
          clampBehavior="none"
          thousandSeparator=","
          prefix="$"
          {...form.getInputProps("amount")}
        />
        <DateField
          label={t("invoice.payment.date")}
          withAsterisk
          maxDate={options.today}
          {...form.getInputProps("date")}
        />
        {options.accountNeeded && (
          <>
            <Select
              label={t("invoice.payment.account")}
              withAsterisk
              data={options.accounts.map((account) => ({ value: account.id, label: account.name }))}
              {...form.getInputProps("accountId")}
            />
            <div>{reload}</div>
          </>
        )}
        <TextInput
          label={t("invoice.reference")}
          maxLength={255}
          {...form.getInputProps("reference")}
        />
        <Group justify="flex-end">
          <Button variant="default" onClick={onClose}>
            {t("common.cancel")}
          </Button>
          <Button type="submit" loading={record.isPending}>
            {t("invoice.payment.record")}
          </Button>
        </Group>
      </Stack>
    </form>
  );
}
