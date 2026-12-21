import {
  Alert,
  Button,
  Group,
  Loader,
  Modal,
  NumberInput,
  Select,
  Stack,
  Text,
} from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  useCreateInvoice,
  useListInvoiceQuoteOptions,
} from "../api/generated/endpoints/invoice-controller/invoice-controller";
import { apiErrorKey } from "../api/http";
import { useFormatDay, useFormatMoney } from "../shared/format";
import { refreshInvoices } from "./invoiceCache";

/**
 * Makes an invoice in Xero from one of the project's quotes: all of it, or a share of it (a deposit or a
 * progress payment). The invoice is a draft in Xero; the business checks and sends it there.
 */
export function CreateInvoiceModal({
  projectId,
  opened,
  onClose,
}: {
  projectId: string;
  opened: boolean;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const quotes = useListInvoiceQuoteOptions(
    { projectId, pageSize: 100 },
    { query: { enabled: opened } },
  );
  const [quoteId, setQuoteId] = useState<string | null>(null);
  const [share, setShare] = useState<number | string>(100);
  const items = quotes.data?.items ?? [];
  const chosen = quoteId ?? items[0]?.id ?? null;
  const quote = items.find((item) => item.id === chosen);
  const shareNumber = typeof share === "number" ? share : Number.NaN;
  const shareValid = shareNumber > 0 && shareNumber <= 100;
  const create = useCreateInvoice({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("invoice.created") });
        void refreshInvoices(queryClient);
        onClose();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });

  return (
    <Modal opened={opened} onClose={onClose} title={t("invoice.create")}>
      {quotes.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : quotes.isError ? (
        <Alert color="red">{t(apiErrorKey(quotes.error))}</Alert>
      ) : items.length === 0 ? (
        <Alert color="yellow">{t("invoice.noQuotes")}</Alert>
      ) : (
        <Stack gap="md">
          <Select
            label={t("invoice.quote")}
            allowDeselect={false}
            value={chosen}
            onChange={setQuoteId}
            data={items.map((item) => ({
              value: item.id,
              label: `${item.number} · ${item.title} · ${formatMoney(item.totalInclGst)} · ${formatDay(item.issueDate)}`,
            }))}
          />
          <NumberInput
            label={t("invoice.share")}
            description={t("invoice.shareHint")}
            min={0.01}
            max={100}
            decimalScale={2}
            suffix="%"
            value={share}
            onChange={setShare}
            error={shareValid ? undefined : t("invoice.shareInvalid")}
          />
          {quote !== undefined && shareValid && (
            <Text size="sm" c="dimmed">
              {t("invoice.preview", {
                amount: formatMoney((quote.subtotalExclGst * shareNumber) / 100),
              })}
            </Text>
          )}
          <Text size="xs" c="dimmed">
            {t("invoice.privacy")}
          </Text>
          <Group justify="flex-end">
            <Button variant="default" onClick={onClose}>
              {t("common.cancel")}
            </Button>
            <Button
              loading={create.isPending}
              disabled={chosen === null || !shareValid}
              onClick={() => {
                if (chosen !== null) {
                  create.mutate({
                    data: { projectId, quoteId: chosen, sharePercent: shareNumber },
                  });
                }
              }}
            >
              {t("invoice.create")}
            </Button>
          </Group>
        </Stack>
      )}
    </Modal>
  );
}
