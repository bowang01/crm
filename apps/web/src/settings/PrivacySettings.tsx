import {
  Alert,
  Badge,
  Button,
  Group,
  Loader,
  Menu,
  Modal,
  Select,
  Stack,
  Table,
  Text,
  Textarea,
  TextInput,
  Title,
  ActionIcon,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { useDebouncedValue } from "@mantine/hooks";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Ellipsis, Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useGetCustomer } from "../api/generated/endpoints/customer-controller/customer-controller";
import {
  getExportPersonDataUrl,
  getListPrivacyRequestsQueryKey,
  useCorrectPersonData,
  useCreatePrivacyRequest,
  useDeclinePrivacyRequest,
  useListPrivacyRequests,
  usePurgePersonData,
  useSearchPeople,
} from "../api/generated/endpoints/privacy-request-controller/privacy-request-controller";
import type { CustomerResponse, PrivacyRequestResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDate } from "../shared/format";
import { SETTINGS_PAGE_SIZE, SettingsPagination } from "./SettingsRows";

const TYPES = ["ACCESS", "CORRECTION", "PURGE"] as const;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const PHONE = /^[0-9 +()-]*$/;

/**
 * Requests of people to see, correct or delete their data (Privacy Act 2020). Admins only: each action
 * answers one request, and the server writes it to the audit log.
 */
export function PrivacySettings() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatDate = useFormatDate();
  const [page, setPage] = useState(1);
  const [dialog, setDialog] = useState<
    { kind: "new" } | { kind: "correct" | "decline"; request: PrivacyRequestResponse } | undefined
  >();
  const requests = useListPrivacyRequests({ page, pageSize: SETTINGS_PAGE_SIZE });
  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: getListPrivacyRequestsQueryKey() });
  const showError = (error: unknown) =>
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
  const purge = usePurgePersonData({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("privacyRequest.purged") });
        // The person is gone: every cached customer, lead and project list may still show them
        void queryClient.invalidateQueries();
      },
      onError: showError,
    },
  });

  const confirmPurge = (request: PrivacyRequestResponse) => {
    modals.openConfirmModal({
      title: t("privacyRequest.purgeTitle", { name: request.personName ?? "" }),
      children: <Text size="sm">{t("privacyRequest.purgeText")}</Text>,
      labels: { confirm: t("privacyRequest.purge"), cancel: t("common.cancel") },
      confirmProps: { color: "red" },
      onConfirm: () => {
        purge.mutate({ id: request.id, data: { confirmed: true } });
      },
    });
  };

  const items = requests.data?.items ?? [];
  return (
    <Stack gap="md">
      <Group justify="space-between">
        <Title order={3}>{t("privacyRequest.title")}</Title>
        <Button
          size="xs"
          leftSection={<Plus size={14} />}
          onClick={() => {
            setDialog({ kind: "new" });
          }}
        >
          {t("privacyRequest.add")}
        </Button>
      </Group>
      <Text size="sm" c="dimmed">
        {t("privacyRequest.hint")}
      </Text>
      {requests.isPending && <Loader size="sm" />}
      {requests.isError && (
        <Alert color="red">
          {t(apiErrorKey(requests.error))}{" "}
          <Button
            size="compact-xs"
            variant="subtle"
            onClick={() => {
              void requests.refetch();
            }}
          >
            {t("common.retry")}
          </Button>
        </Alert>
      )}
      {requests.isSuccess && items.length === 0 && <Text c="dimmed">{t("common.empty")}</Text>}
      {items.length > 0 && (
        <Table.ScrollContainer minWidth={400} type="native">
          <Table verticalSpacing="xs">
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{t("privacyRequest.person")}</Table.Th>
                <Table.Th>{t("privacyRequest.request")}</Table.Th>
                <Table.Th>{t("privacyRequest.received")}</Table.Th>
                <Table.Th>{t("privacyRequest.due")}</Table.Th>
                <Table.Th>{t("common.status")}</Table.Th>
                <Table.Th />
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {items.map((request) => (
                <Table.Tr key={request.id}>
                  <Table.Td>{request.personName ?? t("privacyRequest.gone")}</Table.Td>
                  <Table.Td>{t(`privacyRequest.type.${request.type}`)}</Table.Td>
                  <Table.Td>{formatDate(request.receivedAt)}</Table.Td>
                  <Table.Td>{formatDate(request.dueAt)}</Table.Td>
                  <Table.Td>
                    <Badge
                      color={
                        request.status === "OPEN"
                          ? "orange"
                          : request.status === "COMPLETED"
                            ? "teal"
                            : "gray"
                      }
                    >
                      {t(`privacyRequest.status.${request.status}`)}
                    </Badge>
                  </Table.Td>
                  <Table.Td>
                    {request.status === "OPEN" && (
                      <Menu position="bottom-end">
                        <Menu.Target>
                          <ActionIcon
                            variant="subtle"
                            color="gray"
                            aria-label={t("common.actions", { name: request.personName ?? "" })}
                          >
                            <Ellipsis size={18} />
                          </ActionIcon>
                        </Menu.Target>
                        <Menu.Dropdown>
                          {request.type === "ACCESS" && (
                            <Menu.Item
                              component="a"
                              href={getExportPersonDataUrl(request.id)}
                              download
                              onClick={() => {
                                // The server completes the request when it sends the file
                                window.setTimeout(() => void refresh(), 2000);
                              }}
                            >
                              {t("privacyRequest.export")}
                            </Menu.Item>
                          )}
                          {request.type === "CORRECTION" && (
                            <Menu.Item
                              onClick={() => {
                                setDialog({ kind: "correct", request });
                              }}
                            >
                              {t("privacyRequest.correct")}
                            </Menu.Item>
                          )}
                          {request.type === "PURGE" && (
                            <Menu.Item
                              color="red"
                              onClick={() => {
                                confirmPurge(request);
                              }}
                            >
                              {t("privacyRequest.purge")}
                            </Menu.Item>
                          )}
                          <Menu.Item
                            onClick={() => {
                              setDialog({ kind: "decline", request });
                            }}
                          >
                            {t("privacyRequest.decline")}
                          </Menu.Item>
                        </Menu.Dropdown>
                      </Menu>
                    )}
                    {request.status === "COMPLETED" && request.type === "ACCESS" && (
                      <Button
                        component="a"
                        href={getExportPersonDataUrl(request.id)}
                        download
                        size="compact-xs"
                        variant="subtle"
                      >
                        {t("privacyRequest.exportAgain")}
                      </Button>
                    )}
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
      <SettingsPagination page={page} total={requests.data?.total ?? 0} onChange={setPage} />
      {dialog?.kind === "new" && (
        <NewRequestModal
          onClose={() => {
            setDialog(undefined);
          }}
          onCreated={() => {
            setDialog(undefined);
            void refresh();
          }}
        />
      )}
      {dialog?.kind === "correct" && (
        <CorrectModal
          request={dialog.request}
          onClose={() => {
            setDialog(undefined);
          }}
          onDone={() => {
            setDialog(undefined);
            void queryClient.invalidateQueries();
          }}
        />
      )}
      {dialog?.kind === "decline" && (
        <DeclineModal
          request={dialog.request}
          onClose={() => {
            setDialog(undefined);
          }}
          onDone={() => {
            setDialog(undefined);
            void refresh();
          }}
        />
      )}
    </Stack>
  );
}

function NewRequestModal(props: { onClose: () => void; onCreated: () => void }) {
  const { t } = useTranslation();
  const [type, setType] = useState<(typeof TYPES)[number]>("ACCESS");
  const [search, setSearch] = useState("");
  const [customerId, setCustomerId] = useState<string | null>(null);
  const [text] = useDebouncedValue(search.trim(), 300);
  const people = useSearchPeople({ search: text }, { query: { enabled: text.length >= 2 } });
  const create = useCreatePrivacyRequest({
    mutation: {
      onSuccess: props.onCreated,
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const options = (people.data?.items ?? []).map((person) => ({
    value: person.id,
    label: [
      person.name,
      person.companyName,
      person.email,
      person.deleted ? t("privacyRequest.deletedCustomer") : undefined,
    ]
      .filter(Boolean)
      .join(" · "),
  }));
  return (
    <Modal opened onClose={props.onClose} title={t("privacyRequest.add")}>
      <Stack>
        <Select
          label={t("privacyRequest.request")}
          allowDeselect={false}
          data={TYPES.map((value) => ({ value, label: t(`privacyRequest.type.${value}`) }))}
          value={type}
          onChange={(value) => {
            if (value) setType(value);
          }}
        />
        <Select
          label={t("privacyRequest.person")}
          description={t("privacyRequest.personHint")}
          searchable
          data={options}
          filter={({ options: all }) => all}
          searchValue={search}
          onSearchChange={setSearch}
          value={customerId}
          onChange={setCustomerId}
          nothingFoundMessage={
            text.length >= 2 ? t("privacyRequest.nobody") : t("privacyRequest.typeToSearch")
          }
        />
        <Group justify="flex-end">
          <Button variant="default" onClick={props.onClose}>
            {t("common.cancel")}
          </Button>
          <Button
            disabled={customerId === null}
            loading={create.isPending}
            onClick={() => {
              if (customerId) create.mutate({ data: { type, customerId } });
            }}
          >
            {t("privacyRequest.record")}
          </Button>
        </Group>
      </Stack>
    </Modal>
  );
}

function CorrectModal(props: {
  request: PrivacyRequestResponse;
  onClose: () => void;
  onDone: () => void;
}) {
  const { t } = useTranslation();
  const customerId = props.request.customerId;
  const customer = useGetCustomer(customerId ?? "", {
    query: { enabled: customerId !== undefined },
  });
  return (
    <Modal opened onClose={props.onClose} title={t("privacyRequest.correctTitle")}>
      {customer.isPending && customerId !== undefined && <Loader size="sm" />}
      {customer.isError && <Alert color="red">{t("privacyRequest.cannotLoad")}</Alert>}
      {customer.isSuccess && (
        <CorrectForm
          requestId={props.request.id}
          initial={customer.data}
          onClose={props.onClose}
          onDone={props.onDone}
        />
      )}
    </Modal>
  );
}

function CorrectForm(props: {
  requestId: string;
  initial: CustomerResponse | undefined;
  onClose: () => void;
  onDone: () => void;
}) {
  const { t } = useTranslation();
  const { initial } = props;
  const form = useForm({
    initialValues: {
      name: initial?.name ?? "",
      companyName: initial?.companyName ?? "",
      jobTitle: initial?.jobTitle ?? "",
      phone: initial?.phone ?? "",
      email: initial?.email ?? "",
      addressLine1: initial?.addressLine1 ?? "",
      addressLine2: initial?.addressLine2 ?? "",
      suburb: initial?.suburb ?? "",
      city: initial?.city ?? "",
      postcode: initial?.postcode ?? "",
      remark: initial?.remark ?? "",
    },
    validate: {
      name: (value) => (value.trim() === "" ? t("customer.nameRequired") : null),
      email: (value) =>
        value.trim() !== "" && !EMAIL.test(value.trim()) ? t("customer.emailInvalid") : null,
      phone: (value) => (PHONE.test(value) ? null : t("customer.phoneInvalid")),
    },
  });
  const correct = useCorrectPersonData({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("privacyRequest.corrected") });
        props.onDone();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const text = (key: keyof typeof form.values, label: string) => (
    <TextInput label={label} {...form.getInputProps(key)} />
  );
  return (
    <form
      onSubmit={form.onSubmit((values) => {
        correct.mutate({ id: props.requestId, data: values });
      })}
    >
      <Stack gap="xs">
        <Text size="sm" c="dimmed">
          {t("privacyRequest.correctHint")}
        </Text>
        {text("name", t("common.name"))}
        {text("companyName", t("customer.company"))}
        {text("jobTitle", t("customer.jobTitle"))}
        {text("phone", t("customer.phone"))}
        {text("email", t("customer.email"))}
        {text("addressLine1", t("customer.addressLine1"))}
        {text("addressLine2", t("customer.addressLine2"))}
        {text("suburb", t("customer.suburb"))}
        {text("city", t("customer.city"))}
        {text("postcode", t("customer.postcode"))}
        <Textarea
          label={t("customer.remark")}
          autosize
          minRows={2}
          {...form.getInputProps("remark")}
        />
        <Group justify="flex-end" mt="sm">
          <Button variant="default" onClick={props.onClose}>
            {t("common.cancel")}
          </Button>
          <Button type="submit" loading={correct.isPending}>
            {t("privacyRequest.correct")}
          </Button>
        </Group>
      </Stack>
    </form>
  );
}

function DeclineModal(props: {
  request: PrivacyRequestResponse;
  onClose: () => void;
  onDone: () => void;
}) {
  const { t } = useTranslation();
  const [note, setNote] = useState("");
  const decline = useDeclinePrivacyRequest({
    mutation: {
      onSuccess: props.onDone,
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  return (
    <Modal opened onClose={props.onClose} title={t("privacyRequest.decline")}>
      <Stack>
        <Textarea
          label={t("privacyRequest.reason")}
          description={t("privacyRequest.reasonHint")}
          autosize
          minRows={3}
          maxLength={1000}
          value={note}
          onChange={(event) => {
            setNote(event.currentTarget.value);
          }}
        />
        <Group justify="flex-end">
          <Button variant="default" onClick={props.onClose}>
            {t("common.cancel")}
          </Button>
          <Button
            disabled={note.trim() === ""}
            loading={decline.isPending}
            onClick={() => {
              decline.mutate({ id: props.request.id, data: { note: note.trim() } });
            }}
          >
            {t("privacyRequest.decline")}
          </Button>
        </Group>
      </Stack>
    </Modal>
  );
}
