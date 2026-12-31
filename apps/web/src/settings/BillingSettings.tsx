import {
  Alert,
  Button,
  Group,
  Loader,
  NumberInput,
  SimpleGrid,
  Stack,
  Text,
  Textarea,
  TextInput,
  Title,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import {
  getGetBillingSettingsQueryKey,
  useGetBillingSettings,
  useSaveBillingSettings,
} from "../api/generated/endpoints/tenant-settings-controller/tenant-settings-controller";
import type { BillingSettingsResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { invalidateTenantSettings } from "./tenantSettingsCache";

const PREFIX = /^[A-Za-z0-9/-]{1,8}$/;
const MAX_NUMBER = 999_999_999;

/** Numbering and terms of quotes and invoices. The invoice numbers and note are for invoices made in the CRM. */
export function BillingSettings() {
  const { t } = useTranslation();
  const billing = useGetBillingSettings();

  return (
    <Stack gap="md">
      <Title order={3}>{t("billing.title")}</Title>
      {billing.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : billing.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(billing.error))}
            <Button size="xs" variant="default" onClick={() => void billing.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : (
        // A new version from the server starts the form again from its values
        <BillingForm key={billing.data.version} billing={billing.data} />
      )}
    </Stack>
  );
}

function BillingForm({ billing }: { billing: BillingSettingsResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const wholeNumber = (min: number, max: number, message: string) => (value: number | string) =>
    typeof value === "number" && Number.isInteger(value) && value >= min && value <= max
      ? null
      : message;
  const prefix = (value: string) => (PREFIX.test(value.trim()) ? null : t("billing.prefixInvalid"));
  const form = useForm({
    initialValues: {
      quotePrefix: billing.quotePrefix,
      nextQuoteNumber: billing.nextQuoteNumber as number | string,
      quoteValidDays: billing.quoteValidDays as number | string,
      quoteTerms: billing.quoteTerms ?? "",
      invoicePrefix: billing.invoicePrefix,
      nextInvoiceNumber: billing.nextInvoiceNumber as number | string,
      paymentDays: billing.paymentDays as number | string,
      invoiceNote: billing.invoiceNote ?? "",
    },
    validate: {
      quotePrefix: prefix,
      invoicePrefix: prefix,
      nextQuoteNumber: wholeNumber(1, MAX_NUMBER, t("billing.numberRequired")),
      nextInvoiceNumber: wholeNumber(1, MAX_NUMBER, t("billing.numberRequired")),
      quoteValidDays: wholeNumber(1, 365, t("billing.daysRequired")),
      paymentDays: wholeNumber(1, 365, t("billing.daysRequired")),
    },
  });
  const save = useSaveBillingSettings({
    mutation: {
      onSuccess: (saved) => {
        notifications.show({ color: "green", message: t("billing.saved") });
        // Puts the saved values in the form at once, then marks the other sections stale
        queryClient.setQueryData(getGetBillingSettingsQueryKey(), saved);
        void invalidateTenantSettings(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const values = form.values;
  const number = (
    key: "nextQuoteNumber" | "nextInvoiceNumber" | "quoteValidDays" | "paymentDays",
    label: string,
  ) => (
    <NumberInput
      label={label}
      required
      min={1}
      allowDecimal={false}
      allowNegative={false}
      hideControls
      {...form.getInputProps(key)}
    />
  );
  const next = (prefixValue: string, numberValue: number | string) =>
    t("billing.nextNumber", { number: `${prefixValue.trim()}${String(numberValue)}` });

  return (
    <form
      noValidate
      onSubmit={form.onSubmit((v) => {
        save.mutate({
          data: {
            quotePrefix: v.quotePrefix.trim(),
            nextQuoteNumber: Number(v.nextQuoteNumber),
            quoteValidDays: Number(v.quoteValidDays),
            quoteTerms: v.quoteTerms.trim(),
            invoicePrefix: v.invoicePrefix.trim(),
            nextInvoiceNumber: Number(v.nextInvoiceNumber),
            paymentDays: Number(v.paymentDays),
            invoiceNote: v.invoiceNote.trim(),
            version: billing.version,
          },
        });
      })}
    >
      <Stack maw={720}>
        <Text fw={600}>{t("billing.quotes")}</Text>
        <SimpleGrid cols={{ base: 1, xs: 3 }}>
          <TextInput
            label={t("billing.prefix")}
            required
            maxLength={8}
            {...form.getInputProps("quotePrefix")}
          />
          {number("nextQuoteNumber", t("billing.nextQuote"))}
          {number("quoteValidDays", t("billing.quoteValidDays"))}
        </SimpleGrid>
        <Text size="sm" c="dimmed">
          {next(values.quotePrefix, values.nextQuoteNumber)}
        </Text>
        <Textarea
          label={t("billing.quoteTerms")}
          description={t("billing.quoteTermsHint")}
          autosize
          minRows={3}
          maxLength={5000}
          {...form.getInputProps("quoteTerms")}
        />
        <Text fw={600} mt="md">
          {t("billing.invoices")}
        </Text>
        <Text size="sm" c="dimmed">
          {t("billing.invoicesHint")}
        </Text>
        <SimpleGrid cols={{ base: 1, xs: 3 }}>
          <TextInput
            label={t("billing.prefix")}
            required
            maxLength={8}
            {...form.getInputProps("invoicePrefix")}
          />
          {number("nextInvoiceNumber", t("billing.nextInvoice"))}
          {number("paymentDays", t("billing.paymentDays"))}
        </SimpleGrid>
        <Text size="sm" c="dimmed">
          {next(values.invoicePrefix, values.nextInvoiceNumber)}
        </Text>
        <Textarea
          label={t("billing.invoiceNote")}
          description={t("billing.invoiceNoteHint")}
          autosize
          minRows={2}
          maxLength={2000}
          {...form.getInputProps("invoiceNote")}
        />
        <Group>
          <Button type="submit" disabled={!form.isDirty()} loading={save.isPending}>
            {t("common.save")}
          </Button>
        </Group>
      </Stack>
    </form>
  );
}
