import {
  Alert,
  Box,
  Button,
  Center,
  Checkbox,
  Group,
  Loader,
  Modal,
  Paper,
  Stack,
  Table,
  Text,
  Textarea,
  TextInput,
  Title,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { useDisclosure } from "@mantine/hooks";
import { useQueryClient } from "@tanstack/react-query";
import { CircleCheck, CircleX, FileDown } from "lucide-react";
import { useTranslation } from "react-i18next";
import { useParams } from "react-router";
import {
  getGetQuotePageQueryKey,
  getGetQuotePagePdfUrl,
  useAnswerQuote,
  useGetQuotePage,
} from "../api/generated/endpoints/public-quote-controller/public-quote-controller";
import type { PublicQuoteResponse } from "../api/generated/model";
import { ApiError } from "../api/http";
import {
  formatPublicDay,
  formatPublicMoney,
  formatPublicPercent,
  formatPublicQuantity,
} from "../shared/publicFormat";
import { answerState } from "./publicQuoteState";

/** The page a customer opens from the link of a quote (docs/adr/0010): read it, accept it or decline it. */
export function PublicQuotePage() {
  const { t } = useTranslation();
  const { token = "" } = useParams();
  const page = useGetQuotePage(token, { query: { retry: false, gcTime: 0 } });

  return (
    <Center mih="100vh" bg="gray.0" p="md" style={{ alignItems: "flex-start" }}>
      <Paper withBorder p="xl" w="100%" maw={760}>
        {page.isPending ? (
          <Loader size="sm" aria-label={t("common.loading")} />
        ) : page.isError ? (
          <Alert color="yellow">
            {t(
              page.error instanceof ApiError && page.error.status === 429
                ? "publicQuote.tooMany"
                : "publicQuote.notFound",
            )}
          </Alert>
        ) : (
          <QuoteView token={token} quote={page.data} />
        )}
      </Paper>
    </Center>
  );
}

function QuoteView({ token, quote }: { token: string; quote: PublicQuoteResponse }) {
  const { t } = useTranslation();
  const state = answerState(quote);
  const money = (amount: number) => formatPublicMoney(amount, quote.currency);
  const registered = quote.gstRate > 0;
  const sums: [string, number][] = registered
    ? [
        [t("quote.subtotal"), quote.subtotalExclGst],
        [t("quote.gst", { rate: formatPublicPercent(quote.gstRate) }), quote.gstAmount],
        [t("quote.totalInclGst"), quote.totalInclGst],
      ]
    : [[t("quote.totalNoGst"), quote.subtotalExclGst]];
  const contact = [
    quote.business.address,
    quote.business.phone,
    quote.business.email,
    quote.business.website,
  ]
    .filter(Boolean)
    .join(" · ");

  return (
    <Stack gap="md">
      <Group justify="space-between" align="flex-start">
        <div>
          <Title order={2}>{t("quote.heading", { number: quote.number })}</Title>
          <Text c="dimmed">{quote.title}</Text>
        </div>
        <Button
          variant="default"
          leftSection={<FileDown size={16} />}
          component="a"
          href={getGetQuotePagePdfUrl(token)}
          download
        >
          {t("publicQuote.downloadPdf")}
        </Button>
      </Group>
      <Box>
        <Text size="sm">{t("publicQuote.from", { name: quote.business.name })}</Text>
        {contact && (
          <Text size="xs" c="dimmed">
            {contact}
          </Text>
        )}
        <Text size="sm">{t("publicQuote.forCustomer", { name: quote.customerName })}</Text>
        <Text size="sm">
          {t("publicQuote.validUntil", { date: formatPublicDay(quote.validUntil) })}
        </Text>
      </Box>
      <Table.ScrollContainer minWidth={400} type="native">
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
              <Table.Tr
                key={`${line.description}-${String(line.unitPrice)}-${String(line.quantity)}`}
              >
                <Table.Td>{line.description}</Table.Td>
                <Table.Td ta="right">{formatPublicQuantity(line.quantity)}</Table.Td>
                <Table.Td ta="right">{money(line.unitPrice)}</Table.Td>
                <Table.Td ta="right">{money(line.lineTotal)}</Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
          <Table.Tfoot>
            {sums.map(([label, value]) => (
              <Table.Tr key={label}>
                <Table.Th colSpan={3} ta="right">
                  {label}
                </Table.Th>
                <Table.Th ta="right">{money(value)}</Table.Th>
              </Table.Tr>
            ))}
          </Table.Tfoot>
        </Table>
      </Table.ScrollContainer>
      {quote.note && (
        <Text size="sm" style={{ whiteSpace: "pre-wrap" }}>
          {quote.note}
        </Text>
      )}
      {quote.terms && (
        <Text size="xs" c="dimmed" style={{ whiteSpace: "pre-wrap" }}>
          {quote.terms}
        </Text>
      )}
      <Answer token={token} quote={quote} state={state} />
    </Stack>
  );
}

function Answer({
  token,
  quote,
  state,
}: {
  token: string;
  quote: PublicQuoteResponse;
  state: ReturnType<typeof answerState>;
}) {
  const { t } = useTranslation();
  const businessName = quote.business.name;
  if (state === "ACCEPTED") {
    return (
      <Alert color="teal" icon={<CircleCheck />} role="status">
        {t("publicQuote.acceptedThanks", { name: businessName })}
      </Alert>
    );
  }
  if (state === "DECLINED") {
    return (
      <Alert color="red" icon={<CircleX />} role="status">
        {t("publicQuote.declinedThanks", { name: businessName })}
      </Alert>
    );
  }
  if (state === "EXPIRED") {
    return (
      <Alert color="yellow" title={t("publicQuote.expiredTitle")}>
        {t("publicQuote.expiredText", {
          date: formatPublicDay(quote.validUntil),
          name: businessName,
        })}
      </Alert>
    );
  }
  if (state === "CLOSED") {
    return <Alert color="gray">{t("publicQuote.answeredByHand", { name: businessName })}</Alert>;
  }
  return <AnswerButtons token={token} quote={quote} />;
}

function AnswerButtons({ token, quote }: { token: string; quote: PublicQuoteResponse }) {
  const { t } = useTranslation();
  const [accepting, accept] = useDisclosure(false);
  const [declining, decline] = useDisclosure(false);
  return (
    <Group>
      <Button color="teal" size="md" onClick={accept.open}>
        {t("publicQuote.accept")}
      </Button>
      <Button variant="default" size="md" onClick={decline.open}>
        {t("publicQuote.decline")}
      </Button>
      <AcceptModal token={token} quote={quote} opened={accepting} onClose={accept.close} />
      <DeclineModal token={token} quote={quote} opened={declining} onClose={decline.close} />
    </Group>
  );
}

/** The error of a failed answer: a quote answered meanwhile shows the recorded answer after a reload. */
function AnswerError({ error }: { error: unknown }) {
  const { t } = useTranslation();
  if (error instanceof ApiError && error.status === 409) {
    return <Alert color="yellow">{t("publicQuote.alreadyAnswered")}</Alert>;
  }
  if (error instanceof ApiError && error.status === 429) {
    return <Alert color="yellow">{t("publicQuote.tooMany")}</Alert>;
  }
  return <Alert color="red">{t("errors.INTERNAL_ERROR")}</Alert>;
}

/** The answer comes back as the page, which replaces what the customer sees. */
function useAnswered(token: string, onClose: () => void) {
  const queryClient = useQueryClient();
  return useAnswerQuote({
    mutation: {
      onSuccess: (page) => {
        queryClient.setQueryData(getGetQuotePageQueryKey(token), page);
        onClose();
      },
    },
  });
}

function AcceptModal(props: {
  token: string;
  quote: PublicQuoteResponse;
  opened: boolean;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const answer = useAnswered(props.token, props.onClose);
  const form = useForm({
    initialValues: { name: "", confirmed: false },
    validate: {
      name: (value) => (value.trim() === "" ? t("publicQuote.nameRequired") : null),
      confirmed: (value) => (value ? null : t("publicQuote.confirmRequired")),
    },
  });
  return (
    <Modal opened={props.opened} onClose={props.onClose} title={t("publicQuote.acceptTitle")}>
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          answer.mutate({
            token: props.token,
            data: { answer: "ACCEPT", name: values.name.trim(), confirmed: values.confirmed },
          });
        })}
      >
        <Stack>
          <Text size="sm">{t("publicQuote.acceptText", { number: props.quote.number })}</Text>
          <TextInput
            label={t("publicQuote.yourName")}
            maxLength={200}
            autoComplete="name"
            {...form.getInputProps("name")}
          />
          <Checkbox
            label={t("publicQuote.confirm")}
            {...form.getInputProps("confirmed", { type: "checkbox" })}
          />
          {answer.isError && <AnswerError error={answer.error} />}
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("publicQuote.cancel")}
            </Button>
            <Button type="submit" color="teal" loading={answer.isPending}>
              {t("publicQuote.confirmAccept")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}

function DeclineModal(props: {
  token: string;
  quote: PublicQuoteResponse;
  opened: boolean;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const answer = useAnswered(props.token, props.onClose);
  const form = useForm({ initialValues: { reason: "" } });
  return (
    <Modal opened={props.opened} onClose={props.onClose} title={t("publicQuote.declineTitle")}>
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          const reason = values.reason.trim();
          answer.mutate({
            token: props.token,
            data: { answer: "DECLINE", confirmed: false, ...(reason ? { reason } : {}) },
          });
        })}
      >
        <Stack>
          <Text size="sm">{t("publicQuote.declineText", { name: props.quote.business.name })}</Text>
          <Textarea
            label={t("publicQuote.reason")}
            maxLength={1000}
            autosize
            minRows={3}
            {...form.getInputProps("reason")}
          />
          {answer.isError && <AnswerError error={answer.error} />}
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("publicQuote.cancel")}
            </Button>
            <Button type="submit" loading={answer.isPending}>
              {t("publicQuote.confirmDecline")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
