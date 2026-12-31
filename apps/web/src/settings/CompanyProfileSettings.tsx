import {
  Alert,
  Button,
  Group,
  Loader,
  Modal,
  SimpleGrid,
  Stack,
  Switch,
  Table,
  Text,
  TextInput,
  Title,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { type ReactNode, useState } from "react";
import { useTranslation } from "react-i18next";
import { getGetSessionQueryKey } from "../api/generated/endpoints/session-controller/session-controller";
import {
  useGetCompanyProfile,
  useSaveCompanyProfile,
} from "../api/generated/endpoints/tenant-settings-controller/tenant-settings-controller";
import type { CompanyProfileResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { invalidateTenantSettings } from "./tenantSettingsCache";

const NZBN = /^\d{13}$/;
const GST_NUMBER = /^\d{2,3}-?\d{3}-?\d{3}$/;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

/** Business name and the details shown on quotes and invoices. */
export function CompanyProfileSettings() {
  const { t } = useTranslation();
  const profile = useGetCompanyProfile();
  const [editing, setEditing] = useState(false);

  return (
    <Stack gap="md">
      <Group justify="space-between">
        <Title order={3}>{t("business.profile")}</Title>
        {profile.data && (
          <Button
            size="xs"
            variant="default"
            onClick={() => {
              setEditing(true);
            }}
          >
            {t("common.edit")}
          </Button>
        )}
      </Group>
      <Text size="sm" c="dimmed">
        {t("business.profileHint")}
      </Text>
      {profile.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : profile.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(profile.error))}
            <Button size="xs" variant="default" onClick={() => void profile.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : (
        <ProfileDetails profile={profile.data} />
      )}
      {editing && profile.data && (
        <ProfileModal
          profile={profile.data}
          onClose={() => {
            setEditing(false);
          }}
        />
      )}
    </Stack>
  );
}

function ProfileDetails({ profile }: { profile: CompanyProfileResponse }) {
  const { t } = useTranslation();
  const rows: [string, ReactNode][] = [
    [t("business.name"), profile.name],
    [t("business.legalName"), profile.legalName],
    [t("business.nzbn"), profile.nzbn],
    [
      t("business.gst"),
      profile.gstRegistered
        ? t("business.gstNumberValue", { number: profile.gstNumber ?? "" })
        : t("business.notRegistered"),
    ],
    [t("business.address"), profile.address],
    [t("business.phone"), profile.phone],
    [t("business.email"), profile.email],
    [t("business.website"), profile.website],
    [t("business.bank"), profile.bankAccount],
    [t("business.timeZone"), profile.timeZone],
    [t("business.currency"), profile.currency],
  ];
  return (
    <Table.ScrollContainer minWidth={400} type="native">
      <Table layout="fixed" maw={720}>
        <Table.Tbody>
          {rows.map(([label, value]) => (
            <Table.Tr key={label}>
              <Table.Th w={220} fw={500} c="dimmed">
                {label}
              </Table.Th>
              <Table.Td>{value ?? <Text c="dimmed">{t("common.notSet")}</Text>}</Table.Td>
            </Table.Tr>
          ))}
        </Table.Tbody>
      </Table>
    </Table.ScrollContainer>
  );
}

function ProfileModal(props: { profile: CompanyProfileResponse; onClose: () => void }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const { profile } = props;
  const form = useForm({
    initialValues: {
      name: profile.name,
      legalName: profile.legalName ?? "",
      nzbn: profile.nzbn ?? "",
      gstRegistered: profile.gstRegistered,
      gstNumber: profile.gstNumber ?? "",
      address: profile.address ?? "",
      phone: profile.phone ?? "",
      email: profile.email ?? "",
      website: profile.website ?? "",
      bankAccount: profile.bankAccount ?? "",
    },
    validate: {
      name: (value) => (value.trim() === "" ? t("common.nameRequired") : null),
      nzbn: (value) =>
        value.trim() === "" || NZBN.test(value.trim()) ? null : t("business.nzbnInvalid"),
      gstNumber: (value, values) => {
        if (!values.gstRegistered) return null;
        if (value.trim() === "") return t("business.gstNumberRequired");
        return GST_NUMBER.test(value.trim()) ? null : t("business.gstNumberInvalid");
      },
      email: (value) =>
        value.trim() === "" || EMAIL.test(value.trim()) ? null : t("business.emailInvalid"),
    },
  });
  const save = useSaveCompanyProfile({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("business.saved") });
        // The business name also shows in the menu and when switching business
        void invalidateTenantSettings(queryClient);
        void queryClient.invalidateQueries({ queryKey: getGetSessionQueryKey() });
        props.onClose();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const field = (
    key: "legalName" | "nzbn" | "address" | "phone" | "email" | "website" | "bankAccount",
    label: string,
    maxLength: number,
  ) => <TextInput label={label} maxLength={maxLength} {...form.getInputProps(key)} />;

  return (
    <Modal opened size="lg" onClose={props.onClose} title={t("business.profile")}>
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          save.mutate({
            data: {
              name: values.name.trim(),
              legalName: values.legalName.trim(),
              nzbn: values.nzbn.trim(),
              gstRegistered: values.gstRegistered,
              gstNumber: values.gstRegistered ? values.gstNumber.trim() : "",
              address: values.address.trim(),
              phone: values.phone.trim(),
              email: values.email.trim(),
              website: values.website.trim(),
              bankAccount: values.bankAccount.trim(),
              version: profile.version,
            },
          });
        })}
      >
        <Stack>
          <SimpleGrid cols={{ base: 1, xs: 2 }}>
            <TextInput
              label={t("business.name")}
              required
              maxLength={100}
              data-autofocus
              {...form.getInputProps("name")}
            />
            {field("legalName", t("business.legalName"), 200)}
            {field("nzbn", t("business.nzbn"), 13)}
            {field("website", t("business.website"), 300)}
            {field("phone", t("business.phone"), 30)}
            {field("email", t("business.email"), 256)}
          </SimpleGrid>
          {field("address", t("business.address"), 500)}
          <Switch
            label={t("business.gstRegistered")}
            description={t("business.gstHint")}
            {...form.getInputProps("gstRegistered", { type: "checkbox" })}
          />
          <SimpleGrid cols={{ base: 1, xs: 2 }}>
            {form.values.gstRegistered && (
              <TextInput
                label={t("business.gstNumber")}
                required
                maxLength={11}
                {...form.getInputProps("gstNumber")}
              />
            )}
            {field("bankAccount", t("business.bank"), 30)}
          </SimpleGrid>
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={save.isPending}>
              {t("common.save")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
