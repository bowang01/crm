import {
  Alert,
  Anchor,
  Button,
  Card,
  Group,
  List,
  Loader,
  NumberInput,
  SimpleGrid,
  Stack,
  TextInput,
  Title,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, Check } from "lucide-react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate, useParams } from "react-router";
import { useGetLead, useWinLead } from "../api/generated/endpoints/lead-controller/lead-controller";
import type { LeadResponse } from "../api/generated/model";
import { useGetCompanyProfile } from "../api/generated/endpoints/tenant-settings-controller/tenant-settings-controller";
import { apiErrorKey } from "../api/http";
import { refreshQuotes } from "../quotes/quoteCache";
import { quoteAmounts } from "../quotes/quoteAmounts";
import { DateField } from "../shared/DateField";
import { useFormatMoney, useMoneyInputProps } from "../shared/format";
import { isClosed } from "./leadStages";

/**
 * Winning a lead: the agreed amount and the project it becomes. One request does it all on the server
 * (project, won customer status, quotes linked); this page only collects the values and says what happens.
 */
export function WinLeadPage() {
  const { t } = useTranslation();
  const { id = "" } = useParams();
  const lead = useGetLead(id);

  if (lead.isPending) {
    return <Loader size="sm" aria-label={t("common.loading")} />;
  }
  if (lead.isError) {
    return (
      <Alert color="red">
        <Group justify="space-between">
          {t(apiErrorKey(lead.error))}
          <Button size="xs" variant="default" onClick={() => void lead.refetch()}>
            {t("common.retry")}
          </Button>
        </Group>
      </Alert>
    );
  }
  return (
    <Stack gap="lg">
      <Anchor component={Link} to={`/leads/${id}`} size="sm">
        <Group gap={4}>
          <ArrowLeft size={14} />
          {t("win.back", { name: lead.data.name })}
        </Group>
      </Anchor>
      <Title order={2}>{t("win.title", { name: lead.data.name })}</Title>
      {isClosed(lead.data.stage) ? (
        <Alert color="gray">{t("win.closed")}</Alert>
      ) : (
        <WinForm lead={lead.data} />
      )}
    </Stack>
  );
}

function WinForm({ lead }: { lead: LeadResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const formatMoney = useFormatMoney();
  const moneyInput = useMoneyInputProps();
  const gstRegistered = useGetCompanyProfile().data?.gstRegistered ?? true;
  const win = useWinLead({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("win.done") });
        void refreshQuotes(queryClient);
        void navigate(`/leads/${lead.id}`, { replace: true });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const form = useForm({
    initialValues: {
      projectName: lead.name,
      amount: (lead.amount ?? "") as number | string,
      dueDate: lead.wantedDate ?? null,
    },
    validate: {
      projectName: (value) => (value.trim() === "" ? t("win.projectNameRequired") : null),
      amount: (value) => (typeof value === "number" && value >= 0 ? null : t("win.amountRequired")),
    },
  });
  const values = form.values;
  const amount = typeof values.amount === "number" ? values.amount : undefined;
  const summary = [
    t("win.sumProject", { name: values.projectName.trim() || t("win.noName") }),
    ...(lead.customer ? [t("win.sumCustomer", { name: lead.customer.name })] : []),
    ...(lead.owner ? [t("win.sumOwner", { name: lead.owner.name })] : []),
    ...(lead.hasQuote ? [t("win.sumQuotes")] : []),
    ...(lead.privacyNoticeStatus === "PENDING" ? [t("win.sumNotice")] : []),
    t("win.sumFinal"),
  ];

  return (
    <form
      noValidate
      onSubmit={form.onSubmit((submitted) => {
        win.mutate({
          id: lead.id,
          data: {
            projectName: submitted.projectName.trim(),
            amount: Number(submitted.amount),
            dueDate: submitted.dueDate ?? undefined,
            version: lead.version,
          },
        });
      })}
    >
      <SimpleGrid cols={{ base: 1, md: 3 }} spacing="lg">
        <Card withBorder radius="md" padding="lg" style={{ gridColumn: "span 2" }}>
          <Title order={4} mb="md">
            {t("win.project")}
          </Title>
          <Stack gap="sm">
            <TextInput
              label={t("win.projectName")}
              required
              maxLength={200}
              data-autofocus
              {...form.getInputProps("projectName")}
            />
            <SimpleGrid cols={{ base: 1, sm: 2 }}>
              <NumberInput
                label={t("win.amount")}
                description={
                  amount === undefined || !gstRegistered
                    ? undefined
                    : t("win.inclGst", {
                        amount: formatMoney(
                          quoteAmounts([{ quantity: 1, unitPrice: amount }], true).total,
                        ),
                      })
                }
                inputWrapperOrder={["label", "input", "description", "error"]}
                required
                min={0}
                decimalScale={2}
                hideControls
                {...moneyInput}
                {...form.getInputProps("amount")}
              />
              <DateField label={t("win.dueDate")} {...form.getInputProps("dueDate")} />
            </SimpleGrid>
          </Stack>
        </Card>
        <Card withBorder radius="md" padding="lg">
          <Title order={4} mb="md">
            {t("win.summary")}
          </Title>
          <List size="sm" spacing="xs" icon={<Check size={14} />}>
            {summary.map((line) => (
              <List.Item key={line}>{line}</List.Item>
            ))}
          </List>
          <Button type="submit" fullWidth mt="lg" color="teal" loading={win.isPending}>
            {t("win.submit")}
          </Button>
        </Card>
      </SimpleGrid>
    </form>
  );
}
