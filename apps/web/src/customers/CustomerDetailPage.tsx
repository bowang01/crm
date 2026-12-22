import {
  ActionIcon,
  Alert,
  Anchor,
  Avatar,
  Button,
  Card,
  Group,
  Loader,
  Menu,
  Select,
  SimpleGrid,
  Stack,
  Text,
  Title,
} from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, Ellipsis, ShieldAlert, Trash2, UserRoundPen } from "lucide-react";
import { type ReactNode, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate, useParams } from "react-router";
import {
  useChangeCustomerStage,
  useDeleteCustomer,
  useGetCustomer,
  useMarkCustomerPrivacyNotified,
} from "../api/generated/endpoints/customer-controller/customer-controller";
import { useListStages } from "../api/generated/endpoints/lifecycle-stage-controller/lifecycle-stage-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import type { CustomerResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { CustomerLeads } from "../leads/CustomerLeads";
import { useFormatDate } from "../shared/format";
import { RecordWork } from "../work/RecordWork";
import { forgetCustomer, refreshCustomers } from "./customerCache";
import { CustomerModal } from "./CustomerModal";
import { CustomerStatusBadge } from "./CustomerTags";
import { HandOverModal } from "./HandOverModal";
import { MarketingConsentCard } from "./MarketingConsentCard";

/** One customer: details on top, the records that belong to it below. */
export function CustomerDetailPage() {
  const { t } = useTranslation();
  const { id = "" } = useParams();
  const customer = useGetCustomer(id);
  const role = useGetSession().data?.currentTenant?.role;
  const mayHandOver = role !== undefined && role.handOverScope !== "NONE";
  const mayDelete = role !== undefined && (role.admin || role.canDelete);
  const [editing, setEditing] = useState(false);
  const [handingOver, setHandingOver] = useState(false);

  const back = (
    <Anchor component={Link} to="/customers" size="sm">
      <Group gap={4}>
        <ArrowLeft size={14} />
        {t("customer.back")}
      </Group>
    </Anchor>
  );
  if (customer.isPending) {
    return <Loader size="sm" aria-label={t("common.loading")} />;
  }
  if (customer.isError) {
    return (
      <Stack>
        {back}
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(customer.error))}
            <Button size="xs" variant="default" onClick={() => void customer.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      </Stack>
    );
  }
  const data = customer.data;
  const subtitle = [data.jobTitle, data.companyName].filter(Boolean).join(", ");

  return (
    <Stack gap="lg">
      {back}
      <Group justify="space-between" align="flex-start">
        <Group gap="md">
          <Avatar name={data.name} color="initials" size={48} />
          <div>
            <Group gap="sm">
              <Title order={2}>{data.name}</Title>
              <CustomerStatusBadge stage={data.stage} />
            </Group>
            {subtitle && <Text c="dimmed">{subtitle}</Text>}
          </div>
        </Group>
        <Group gap="xs">
          <Button
            variant="default"
            onClick={() => {
              setEditing(true);
            }}
          >
            {t("common.edit")}
          </Button>
          {mayHandOver && (
            <Button
              variant="default"
              leftSection={<UserRoundPen size={16} />}
              onClick={() => {
                setHandingOver(true);
              }}
            >
              {t("customer.handOver")}
            </Button>
          )}
          {mayDelete && <MoreActions customer={data} />}
        </Group>
      </Group>
      {data.privacyNoticeStatus === "PENDING" && <PrivacyAlert customer={data} />}
      <Details customer={data} />
      <MarketingConsentCard customer={data} />
      <SimpleGrid cols={{ base: 1, md: 2 }}>
        <CustomerLeads customerId={data.id} />
        <Panel title={t("customer.projects")} empty={t("customer.noProjects")} />
      </SimpleGrid>
      <RecordWork subject={{ customerId: data.id }} />
      {editing && (
        <CustomerModal
          customer={data}
          onClose={() => {
            setEditing(false);
          }}
        />
      )}
      {handingOver && (
        <HandOverModal
          customer={data}
          onClose={() => {
            setHandingOver(false);
          }}
        />
      )}
    </Stack>
  );
}

/** Delete, for roles with the switch. The server refuses while the customer has open work. */
function MoreActions({ customer }: { customer: CustomerResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const remove = useDeleteCustomer({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("customer.deleted") });
        void navigate("/customers");
        void forgetCustomer(queryClient, customer.id);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  return (
    <Menu position="bottom-end">
      <Menu.Target>
        <ActionIcon
          variant="default"
          size="lg"
          aria-label={t("customer.actions")}
          loading={remove.isPending}
        >
          <Ellipsis size={18} />
        </ActionIcon>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Item
          color="red"
          leftSection={<Trash2 size={14} />}
          onClick={() => {
            modals.openConfirmModal({
              title: t("customer.deleteTitle", { name: customer.name }),
              children: <Text size="sm">{t("customer.deleteText")}</Text>,
              labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
              confirmProps: { color: "red" },
              onConfirm: () => {
                remove.mutate({ id: customer.id });
              },
            });
          }}
        >
          {t("common.delete")}
        </Menu.Item>
      </Menu.Dropdown>
    </Menu>
  );
}

function Details({ customer }: { customer: CustomerResponse }) {
  const { t } = useTranslation();
  const formatDate = useFormatDate();
  const address = [
    customer.addressLine1,
    customer.addressLine2,
    customer.suburb,
    [customer.city, customer.postcode].filter(Boolean).join(" "),
  ]
    .filter(Boolean)
    .join(", ");
  const privacy =
    customer.privacyNoticeStatus === "NOTIFIED" && customer.privacyNotifiedAt
      ? t("privacy.notifiedOn", { date: formatDate(customer.privacyNotifiedAt) })
      : t(`privacy.${customer.privacyNoticeStatus}`);
  const items: [string, ReactNode][] = [
    [t("customer.status"), <StageSelect key="stage" customer={customer} />],
    [
      t("customer.phone"),
      customer.phone && <Anchor href={`tel:${customer.phone}`}>{customer.phone}</Anchor>,
    ],
    [
      t("customer.email"),
      customer.email && <Anchor href={`mailto:${customer.email}`}>{customer.email}</Anchor>,
    ],
    [t("customer.company"), customer.companyName],
    [t("customer.jobTitle"), customer.jobTitle],
    [t("customer.owner"), customer.owner?.name ?? t("customer.enquiryOnly")],
    [t("customer.team"), customer.team?.name],
    [t("customer.address"), address],
    [t("customer.enquiryType"), customer.enquiryType?.name],
    [
      t("customer.source"),
      [customer.source?.name, customer.sourceDetail].filter(Boolean).join(", "),
    ],
    [t("privacy.label"), privacy],
    [t("customer.createdOn"), formatDate(customer.createdAt)],
  ];

  return (
    <Card withBorder radius="md" padding="lg">
      <Title order={4} mb="md">
        {t("customer.details")}
      </Title>
      <SimpleGrid cols={{ base: 1, sm: 2, lg: 3 }} spacing="md" verticalSpacing="sm">
        {items.map(([label, value]) => (
          <div key={label}>
            <Text size="xs" c="dimmed">
              {label}
            </Text>
            <Text size="sm" component="div">
              {value || "—"}
            </Text>
          </div>
        ))}
      </SimpleGrid>
      {customer.remark && (
        <Stack gap={2} mt="md">
          <Text size="xs" c="dimmed">
            {t("customer.remark")}
          </Text>
          <Text size="sm" style={{ whiteSpace: "pre-wrap" }}>
            {customer.remark}
          </Text>
        </Stack>
      )}
    </Card>
  );
}

/** Customers with an owner change status by hand; Enquiry only ones get one with their first owner. */
function StageSelect({ customer }: { customer: CustomerResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const stages = useListStages({ kind: "CUSTOMER" });
  const change = useChangeCustomerStage({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("customer.statusChanged") });
        void refreshCustomers(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  if (customer.stage === undefined) {
    return <CustomerStatusBadge stage={undefined} />;
  }
  return (
    <Select
      size="xs"
      w={180}
      allowDeselect={false}
      aria-label={t("customer.status")}
      disabled={change.isPending}
      value={customer.stage.id}
      onChange={(stageId) => {
        if (stageId !== null && stageId !== customer.stage?.id) {
          change.mutate({ id: customer.id, data: { stageId, version: customer.version } });
        }
      }}
      data={(stages.data ?? [{ ...customer.stage }]).map((stage) => ({
        value: stage.id,
        label: stage.name,
      }))}
    />
  );
}

function PrivacyAlert({ customer }: { customer: CustomerResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const mark = useMarkCustomerPrivacyNotified({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("privacy.marked") });
        void refreshCustomers(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  return (
    <Alert color="yellow" icon={<ShieldAlert size={18} />} title={t("privacy.PENDING")}>
      <Group justify="space-between" wrap="nowrap" align="flex-start">
        <Text size="sm">{t("privacy.why", { name: customer.name })}</Text>
        <Button
          size="xs"
          variant="white"
          color="yellow"
          loading={mark.isPending}
          onClick={() => {
            mark.mutate({ id: customer.id, data: { version: customer.version } });
          }}
        >
          {t("privacy.mark")}
        </Button>
      </Group>
    </Alert>
  );
}

/** A block below the details; projects fill it in Sprint 6. */
function Panel({ title, empty }: { title: string; empty: string }) {
  return (
    <Card withBorder radius="md" padding="lg">
      <Title order={4} mb="sm">
        {title}
      </Title>
      <Text size="sm" c="dimmed">
        {empty}
      </Text>
    </Card>
  );
}
