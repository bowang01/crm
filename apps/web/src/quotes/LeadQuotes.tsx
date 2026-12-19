import { Alert, Anchor, Button, Card, Group, Loader, Stack, Text, Title } from "@mantine/core";
import { FilePlus2 } from "lucide-react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useListQuotes } from "../api/generated/endpoints/quote-controller/quote-controller";
import { apiErrorKey } from "../api/http";
import { useFormatDay, useFormatMoney } from "../shared/format";
import { QuoteStatusBadge } from "./QuoteStatusBadge";

/** The quotes of a lead, newest first; an open lead can get a new one. */
export function LeadQuotes({
  leadId,
  open,
  onCreate,
}: {
  leadId: string;
  open: boolean;
  onCreate: () => void;
}) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const quotes = useListQuotes({ leadId, pageSize: 100 });

  return (
    <Card withBorder radius="md" padding="lg">
      <Group justify="space-between" mb="md">
        <Title order={4}>{t("quote.title")}</Title>
        {open && (
          <Button
            size="xs"
            variant="light"
            leftSection={<FilePlus2 size={14} />}
            onClick={onCreate}
          >
            {t("quote.create")}
          </Button>
        )}
      </Group>
      {quotes.isPending ? (
        <Loader size="xs" aria-label={t("common.loading")} />
      ) : quotes.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(quotes.error))}
            <Button size="xs" variant="default" onClick={() => void quotes.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : quotes.data.items.length === 0 ? (
        <Text size="sm" c="dimmed">
          {t("quote.empty")}
        </Text>
      ) : (
        <Stack gap="sm">
          {quotes.data.items.map((quote) => (
            <div key={quote.id}>
              <Group justify="space-between" wrap="nowrap">
                <Anchor component={Link} to={`/quotes/${quote.id}`} fw={600}>
                  {quote.number}
                </Anchor>
                <Text size="sm" fw={600}>
                  {formatMoney(quote.subtotalExclGst)}
                </Text>
              </Group>
              <Group gap="xs">
                <QuoteStatusBadge status={quote.status} />
                <Text size="xs" c="dimmed">
                  {[quote.title, t("quote.valid", { date: formatDay(quote.validUntil) })].join(
                    ", ",
                  )}
                </Text>
              </Group>
            </div>
          ))}
        </Stack>
      )}
    </Card>
  );
}
