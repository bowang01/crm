import {
  Alert,
  Anchor,
  Button,
  Card,
  Group,
  Loader,
  SimpleGrid,
  Stack,
  Table,
  Text,
  Title,
} from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, CircleCheck, CircleX, FileDown, Mail, Undo2 } from "lucide-react";
import { type ReactNode, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useParams } from "react-router";
import {
  getGetQuotePdfUrl,
  useChangeQuoteStatus,
  useGetQuote,
} from "../api/generated/endpoints/quote-controller/quote-controller";
import type { QuoteResponse, QuoteResponseStatus } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import {
  useFormatDay,
  useFormatMoney,
  useFormatPercent,
  useFormatQuantity,
} from "../shared/format";
import { SendMessageModal } from "../messaging/SendMessageModal";
import { refreshQuotes } from "./quoteCache";
import { QuoteStatusBadge } from "./QuoteStatusBadge";

/** One sent quote: its lines and amounts as sent, and the customer's answer recorded by hand. */
export function QuoteDetailPage() {
  const { t } = useTranslation();
  const { id = "" } = useParams();
  const quote = useGetQuote(id);

  if (quote.isPending) {
    return <Loader size="sm" aria-label={t("common.loading")} />;
  }
  if (quote.isError) {
    return (
      <Alert color="red">
        <Group justify="space-between">
          {t(apiErrorKey(quote.error))}
          <Button size="xs" variant="default" onClick={() => void quote.refetch()}>
            {t("common.retry")}
          </Button>
        </Group>
      </Alert>
    );
  }
  const data = quote.data;
  return (
    <Stack gap="lg">
      {data.lead.mayOpen && (
        <Anchor component={Link} to={`/leads/${data.lead.id}`} size="sm">
          <Group gap={4}>
            <ArrowLeft size={14} />
            {t("quote.back", { name: data.lead.name })}
          </Group>
        </Anchor>
      )}
      <Group justify="space-between" align="flex-start">
        <div>
          <Group gap="sm">
            <Title order={2}>{t("quote.heading", { number: data.number })}</Title>
            <QuoteStatusBadge status={data.status} />
          </Group>
          <Text c="dimmed">{data.title}</Text>
        </div>
        <Group gap="xs">
          <Button
            variant="default"
            leftSection={<FileDown size={16} />}
            component="a"
            href={getGetQuotePdfUrl(data.id)}
            download
          >
            {t("quote.pdf")}
          </Button>
          {data.lead.mayOpen && <EmailQuoteButton quote={data} />}
          <StatusButtons quote={data} />
        </Group>
      </Group>
      <Facts quote={data} />
      <Lines quote={data} />
    </Stack>
  );
}

/** Emails the quote with its PDF to the person of its lead. */
function EmailQuoteButton({ quote }: { quote: QuoteResponse }) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  return (
    <>
      <Button
        variant="default"
        leftSection={<Mail size={16} />}
        onClick={() => {
          setOpen(true);
        }}
      >
        {t("messaging.emailQuote")}
      </Button>
      {open && (
        <SendMessageModal
          subject={{ leadId: quote.lead.id }}
          channel="EMAIL"
          quote={{ id: quote.id, number: quote.number, title: quote.title }}
          onClose={() => {
            setOpen(false);
          }}
        />
      )}
    </>
  );
}

function StatusButtons({ quote }: { quote: QuoteResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const change = useChangeQuoteStatus({
    mutation: {
      onSuccess: (changed) => {
        notifications.show({
          color: "green",
          message: t(`quote.statusChanged_${changed.status}`),
        });
        void refreshQuotes(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const set = (status: QuoteResponseStatus) => {
    change.mutate({ id: quote.id, data: { status, version: quote.version } });
  };
  if (quote.status !== "SENT") {
    return (
      <Button
        variant="default"
        leftSection={<Undo2 size={16} />}
        loading={change.isPending}
        onClick={() => {
          set("SENT");
        }}
      >
        {t("quote.markSent")}
      </Button>
    );
  }
  return (
    <Group gap="xs">
      <Button
        color="teal"
        leftSection={<CircleCheck size={16} />}
        loading={change.isPending}
        onClick={() => {
          set("ACCEPTED");
        }}
      >
        {t("quote.markAccepted")}
      </Button>
      <Button
        variant="default"
        leftSection={<CircleX size={16} />}
        disabled={change.isPending}
        onClick={() => {
          set("DECLINED");
        }}
      >
        {t("quote.markDeclined")}
      </Button>
    </Group>
  );
}

function Facts({ quote }: { quote: QuoteResponse }) {
  const { t } = useTranslation();
  const formatDay = useFormatDay();
  const lead = quote.lead.mayOpen ? (
    <Anchor component={Link} to={`/leads/${quote.lead.id}`}>
      {quote.lead.name}
    </Anchor>
  ) : (
    quote.lead.name
  );
  const customer =
    quote.customer === undefined ? undefined : quote.customer.mayOpen ? (
      <Anchor component={Link} to={`/customers/${quote.customer.id}`}>
        {quote.customer.name}
      </Anchor>
    ) : (
      quote.customer.name
    );
  const items: [string, ReactNode][] = [
    [t("quote.customer"), customer],
    [t("quote.lead"), lead],
    [t("quote.issued"), formatDay(quote.issueDate)],
    [t("quote.validUntil"), formatDay(quote.validUntil)],
    [t("quote.madeBy"), quote.owner?.name],
  ];
  return (
    <Card withBorder radius="md" padding="lg">
      <SimpleGrid cols={{ base: 1, sm: 2, lg: 5 }} spacing="md">
        {items.map(([label, value]) => (
          <div key={label}>
            <Text size="xs" c="dimmed">
              {label}
            </Text>
            <Text size="sm" component="div">
              {value ?? "—"}
            </Text>
          </div>
        ))}
      </SimpleGrid>
      {quote.note && (
        <Stack gap={2} mt="md">
          <Text size="xs" c="dimmed">
            {t("quote.note")}
          </Text>
          <Text size="sm" style={{ whiteSpace: "pre-wrap" }}>
            {quote.note}
          </Text>
        </Stack>
      )}
    </Card>
  );
}

function Lines({ quote }: { quote: QuoteResponse }) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const formatQuantity = useFormatQuantity();
  const formatPercent = useFormatPercent();
  const registered = quote.gstRate > 0;
  const sums: [string, number][] = registered
    ? [
        [t("quote.subtotal"), quote.subtotalExclGst],
        [t("quote.gst", { rate: formatPercent(quote.gstRate) }), quote.gstAmount],
        [t("quote.totalInclGst"), quote.totalInclGst],
      ]
    : [[t("quote.totalNoGst"), quote.subtotalExclGst]];
  return (
    <Card withBorder radius="md" padding="lg">
      <Table verticalSpacing="sm">
        <Table.Thead>
          <Table.Tr>
            <Table.Th>{t("quote.description")}</Table.Th>
            <Table.Th ta="right">{t("quote.quantity")}</Table.Th>
            <Table.Th ta="right">{t("quote.price")}</Table.Th>
            <Table.Th ta="right">{t("quote.sum")}</Table.Th>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {quote.lines.map((line) => (
            <Table.Tr key={line.lineNo}>
              <Table.Td>{line.description}</Table.Td>
              <Table.Td ta="right">{formatQuantity(line.quantity)}</Table.Td>
              <Table.Td ta="right">{formatMoney(line.unitPrice)}</Table.Td>
              <Table.Td ta="right">{formatMoney(line.lineTotal)}</Table.Td>
            </Table.Tr>
          ))}
        </Table.Tbody>
        <Table.Tfoot>
          {sums.map(([label, value]) => (
            <Table.Tr key={label}>
              <Table.Th colSpan={3} ta="right">
                {label}
              </Table.Th>
              <Table.Th ta="right">{formatMoney(value)}</Table.Th>
            </Table.Tr>
          ))}
        </Table.Tfoot>
      </Table>
    </Card>
  );
}
