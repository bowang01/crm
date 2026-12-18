import {
  ActionIcon,
  Alert,
  Badge,
  Button,
  Card,
  Group,
  NumberInput,
  Select,
  Table,
  Text,
  Textarea,
  TextInput,
  Title,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import dayjs from "dayjs";
import { ArrowLeft, CircleCheck, CircleX, Plus, Printer, Trash2 } from "lucide-react";
import type { ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { useParams } from "react-router";
import type { ActionTarget } from "./actions";
import { DateField, FormModal, opt, useRules } from "./forms";
import { formatDay, formatMoney, useTime, withGst } from "./format";
import { isClosedStage, type Quote, quoteTotal, type Service } from "./model";
import { userName, useStore } from "./store";
import { toast } from "./toast";
import { Muted, NotFound, Panel, TextLink } from "./ui";

const COLORS = { SENT: "indigo", ACCEPTED: "teal", DECLINED: "red" } as const;

interface Line {
  description: string;
  quantity: number | string;
  price: number | string;
}

const lineOf = (service: Service, quantity: number): Line => ({
  description: service.unit ? `${service.name}, per ${service.unit}` : service.name,
  quantity,
  price: service.price,
});

/** Builds a quote, from a standard quote, the price list or from nothing. */
export function QuoteBuilder({ target, onClose }: { target: ActionTarget; onClose: () => void }) {
  const { t } = useTranslation();
  const time = useTime();
  const rules = useRules();
  const { addQuote, billing, services, packages } = useStore();
  const form = useForm({
    initialValues: {
      lines: [{ description: target.title, quantity: 1, price: target.amount ?? "" }] as Line[],
      validUntil: dayjs(time.today()).add(billing.quoteValidDays, "day").format("YYYY-MM-DD") as string | null,
      note: "",
    },
    validate: {
      lines: { description: rules.required, quantity: rules.required, price: rules.required },
      validUntil: rules.required,
    },
  });
  const lines = form.values.lines.map((x) => ({
    description: x.description,
    quantity: Number(x.quantity),
    price: Number(x.price),
  }));
  const total = quoteTotal({ lines });

  return (
    <FormModal
      size="xl"
      title={t("quote.create")}
      okText={t("quote.send")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ validUntil, note }) => {
        const number = addQuote(target.links, {
          title: target.title,
          customer: target.person ?? "",
          lines,
          validUntil: validUntil ?? "",
          note: opt(note),
        });
        toast.success(t("quote.sent", { number }));
        onClose();
      })}
    >
      <Select
        label={t("quote.template")}
        placeholder={t("template.choose")}
        data={packages.map((x) => ({ value: x.id, label: x.name }))}
        onChange={(id) => {
          const pack = packages.find((x) => x.id === id);
          if (pack)
            form.setFieldValue(
              "lines",
              pack.lines.flatMap((l) => {
                const service = services.find((s) => s.id === l.serviceId);
                return service ? [lineOf(service, l.quantity)] : [];
              }),
            );
        }}
      />
      <div>
        <Group gap="xs" mb={4} fz="sm" fw={500} wrap="nowrap">
          <span style={{ flex: 1 }}>{t("invoice.description")}</span>
          <span style={{ width: 80 }}>{t("quote.quantity")}</span>
          <span style={{ width: 130 }}>{t("quote.price")}</span>
          <span style={{ width: 28 }} />
        </Group>
        {form.values.lines.map((_, i) => (
          <Group key={i} gap="xs" mb="xs" wrap="nowrap" align="flex-start">
            <TextInput
              flex={1}
              aria-label={t("invoice.description")}
              {...form.getInputProps(`lines.${i}.description`)}
            />
            <NumberInput
              w={80}
              min={0}
              hideControls
              aria-label={t("quote.quantity")}
              {...form.getInputProps(`lines.${i}.quantity`)}
            />
            <NumberInput
              w={130}
              prefix="$"
              thousandSeparator=","
              min={0}
              decimalScale={2}
              hideControls
              aria-label={t("quote.price")}
              {...form.getInputProps(`lines.${i}.price`)}
            />
            <ActionIcon
              variant="subtle"
              color="gray"
              mt={4}
              aria-label={t("common.delete")}
              disabled={form.values.lines.length === 1}
              onClick={() => form.removeListItem("lines", i)}
            >
              <Trash2 size={16} />
            </ActionIcon>
          </Group>
        ))}
        <Group justify="space-between" align="flex-start">
          <Button
            size="xs"
            variant="light"
            leftSection={<Plus size={14} />}
            onClick={() =>
              form.insertListItem("lines", { description: "", quantity: 1, price: "" })
            }
          >
            {t("quote.addLine")}
          </Button>
          <Select
            size="xs"
            w={260}
            searchable
            value={null}
            placeholder={t("price.fromList")}
            aria-label={t("price.fromList")}
            data={services
              .filter((x) => x.active)
              .map((x) => ({ value: x.id, label: `${x.name}, ${formatMoney(x.price)}` }))}
            onChange={(id) => {
              const service = services.find((x) => x.id === id);
              if (!service) return;
              const lines = form.values.lines.filter((x) => x.description || x.price !== "");
              form.setFieldValue("lines", [...lines, lineOf(service, 1)]);
            }}
          />
          <div style={{ textAlign: "right", marginLeft: "auto" }}>
            <Text fw={700}>
              {t("quote.total")} {formatMoney(total)}
            </Text>
            <Text size="sm" c="dimmed">
              {t("lead.inclGstValue", { amount: formatMoney(withGst(total)) })}
            </Text>
          </div>
        </Group>
      </div>
      <DateField label={t("quote.validUntil")} required {...form.getInputProps("validUntil")} />
      <Textarea label={t("meeting.note")} rows={2} {...form.getInputProps("note")} />
    </FormModal>
  );
}

/** Shown once a quote was sent. */
export function QuotePanel({ by, id }: Pick<ActionTarget, "by" | "id">) {
  const { t } = useTranslation();
  const { quotes } = useStore();
  const rows = quotes.filter((q) => q[by] === id);
  return (
    <Panel title={t("quote.title")} count={rows.length}>
      {rows.length === 0 && <Muted>{t("quote.empty")}</Muted>}
      <ul className="rows">
        {rows.map((q) => (
          <li key={q.id}>
            <div className="row-line">
              <strong>{q.number}</strong>
              <span className="number">{formatMoney(quoteTotal(q))}</span>
            </div>
            <div className="row-sub">
              <Badge color={COLORS[q.status]}>{t(`quote.${q.status}`)}</Badge>
              <span>{t("quote.valid", { date: formatDay(q.validUntil) })}</span>
            </div>
            <Text size="sm" mt={4}>
              <TextLink plain to={`/customer/quote/${q.id}`}>
                {t("quote.open")}
              </TextLink>
            </Text>
          </li>
        ))}
      </ul>
    </Panel>
  );
}

/** The frame around pages that customers open from an email, without signing in. */
export function CustomerPage({ back, children }: { back: string; children: ReactNode }) {
  const { t } = useTranslation();
  const { tenant } = useStore();
  return (
    <>
      <div className="proto-bar">
        <strong>{t("proto.label")}</strong>
        <span className="proto-hint">{t("customer.hint")}</span>
        <TextLink to={back}>
          <ArrowLeft size={13} /> {t("customer.back")}
        </TextLink>
      </div>
      <main className="customer">
        <Title order={2} fz="lg">
          {tenant.name}
        </Title>
        <Text size="xs" c="dimmed" mb="md">
          {[
            tenant.address,
            tenant.phone,
            tenant.email,
            tenant.gstNumber && t("business.gstNumberValue", { number: tenant.gstNumber }),
            tenant.nzbn && `NZBN ${tenant.nzbn}`,
          ]
            .filter(Boolean)
            .join(" · ")}
        </Text>
        {children}
      </main>
    </>
  );
}

/** Accepting a quote wins the lead, without anybody in the office doing anything. */
export function CustomerQuote() {
  const { t } = useTranslation();
  const { id } = useParams();
  const { quotes, leads, billing, answerQuote, winLead } = useStore();
  const quote = quotes.find((q) => q.id === id);
  if (!quote) return <NotFound back={{ to: "/leads", label: t("lead.title") }} />;
  const lead = leads.find((l) => l.id === quote.leadId);

  const accept = () => {
    answerQuote(quote.id, "ACCEPTED");
    if (!lead || isClosedStage(lead.stage)) return;
    winLead(lead.id, {
      amount: quoteTotal(quote),
      project: { name: lead.projectName, dueDate: lead.targetDate },
    });
  };

  return (
    <CustomerPage
      back={quote.projectId ? `/projects/${quote.projectId}` : `/leads/${quote.leadId}`}
    >
      <Card padding="xl">
        <Group justify="space-between" align="flex-start">
          <div>
            <Title order={1} fz={24}>
              {t("quote.heading", { number: quote.number })}
            </Title>
            <Text c="dimmed">{quote.title}</Text>
          </div>
          <Button
            variant="default"
            leftSection={<Printer size={16} />}
            onClick={() => window.print()}
          >
            {t("quote.pdf")}
          </Button>
        </Group>
        <Text size="sm" my="md">
          {[
            quote.customer && t("quote.for", { name: quote.customer }),
            t("quote.valid", { date: formatDay(quote.validUntil) }),
            t("quote.from", { name: userName(quote.ownerId) }),
          ]
            .filter(Boolean)
            .join(", ")}
        </Text>
        <QuoteLines quote={quote} />
        {quote.note && (
          <Text size="sm" mt="md" className="entry-text">
            {quote.note}
          </Text>
        )}
        {billing.quoteTerms && (
          <Text size="xs" c="dimmed" mt="md" className="entry-text">
            {billing.quoteTerms}
          </Text>
        )}
        {quote.status === "SENT" ? (
          <Group mt="xl">
            <Button size="md" color="teal" onClick={accept}>
              {t("quote.accept")}
            </Button>
            <Button size="md" variant="default" onClick={() => answerQuote(quote.id, "DECLINED")}>
              {t("quote.decline")}
            </Button>
          </Group>
        ) : (
          <Alert
            mt="xl"
            color={COLORS[quote.status]}
            icon={quote.status === "ACCEPTED" ? <CircleCheck /> : <CircleX />}
          >
            {t(`quote.${quote.status}_thanks`)}
          </Alert>
        )}
      </Card>
    </CustomerPage>
  );
}

function QuoteLines({ quote }: { quote: Quote }) {
  const { t } = useTranslation();
  const { tenant } = useStore();
  const total = quoteTotal(quote);
  const sums: [string, number][] = tenant.gstRegistered
    ? [
        [t("quote.total"), total],
        [t("quote.gst"), withGst(total) - total],
        [t("lead.inclGst"), withGst(total)],
      ]
    : [[t("quote.totalNoGst"), total]];
  return (
    <Table verticalSpacing="sm">
      <Table.Thead>
        <Table.Tr>
          <Table.Th>{t("invoice.description")}</Table.Th>
          <Table.Th ta="right">{t("quote.quantity")}</Table.Th>
          <Table.Th ta="right">{t("quote.price")}</Table.Th>
          <Table.Th ta="right">{t("quote.sum")}</Table.Th>
        </Table.Tr>
      </Table.Thead>
      <Table.Tbody>
        {quote.lines.map((x, i) => (
          <Table.Tr key={i}>
            <Table.Td>{x.description}</Table.Td>
            <Table.Td ta="right">{x.quantity}</Table.Td>
            <Table.Td ta="right">{formatMoney(x.price)}</Table.Td>
            <Table.Td ta="right">{formatMoney(x.quantity * x.price)}</Table.Td>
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
  );
}
