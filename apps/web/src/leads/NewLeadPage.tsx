import {
  Alert,
  Anchor,
  Button,
  Card,
  Group,
  Select,
  SimpleGrid,
  Stack,
  Text,
  TextInput,
  Textarea,
  Title,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { useDebouncedValue } from "@mantine/hooks";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, TriangleAlert, UserCheck } from "lucide-react";
import { useEffect, useRef } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate, useSearchParams } from "react-router";
import {
  useGetCustomer,
  useMatchCustomer,
} from "../api/generated/endpoints/customer-controller/customer-controller";
import { useListEnquiryTypes } from "../api/generated/endpoints/enquiry-type-controller/enquiry-type-controller";
import { useCreateLead } from "../api/generated/endpoints/lead-controller/lead-controller";
import { useListLeadSources } from "../api/generated/endpoints/lead-source-controller/lead-source-controller";
import {
  useGetInboxMessage,
  useSaveInboxMessage,
} from "../api/generated/endpoints/inbox-controller/inbox-controller";
import { refreshInbox } from "../inbox/inboxCache";
import {
  getGetPoolSummaryQueryKey,
  getListPoolEnquiriesQueryKey,
  useGetPoolEnquiry,
} from "../api/generated/endpoints/pool-controller/pool-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import type { CreateLeadRequest } from "../api/generated/model";
import { ApiError, apiErrorKey } from "../api/http";
import { MemberSelect } from "../customers/MemberSelect";
import { useSelectState } from "../customers/selectState";
import { DateField } from "../shared/DateField";
import { CustomerSelect } from "./CustomerSelect";
import { refreshLeads } from "./leadCache";
import { useMaySeeLead } from "./useMaySeeLead";

const EMAIL = /^\S+@\S+\.\S+$/;
const PHONE = /^[0-9 +()-]*$/;
/** Fewer digits are not matched to a customer (the server's rule). */
const MIN_PHONE_DIGITS = 6;

interface Values {
  name: string;
  enquiryTypeId: string | null;
  description: string;
  siteAddress: string;
  wantedDate: string | null;
  expectedCloseDate: string | null;
  customerId: string | null;
  personName: string;
  companyName: string;
  jobTitle: string;
  phone: string;
  email: string;
  sourceId: string | null;
  sourceDetail: string;
  ownerId: string | null;
}

const optional = (value: string) => (value.trim() === "" ? undefined : value.trim());

/**
 * A new lead, opened empty or for a customer (?customer=id). Without a customer the person is matched
 * to a known customer by email or phone, or becomes a new one.
 */
export function NewLeadPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [params] = useSearchParams();
  const fromCustomer = params.get("customer");
  const session = useGetSession().data;
  const me = session?.user;
  const sources = useListLeadSources({ active: true, pageSize: 100 });
  const enquiryTypes = useListEnquiryTypes({ active: true, pageSize: 100 });
  const initialCustomer = useGetCustomer(fromCustomer ?? "", {
    query: { enabled: fromCustomer !== null },
  });
  const selectState = useSelectState();
  // An enquiry of the pool (?pool=id) fills the form once; saving the lead takes it out of the pool
  const poolId = params.get("pool");
  const poolEnquiry = useGetPoolEnquiry(poolId ?? "", { query: { enabled: poolId !== null } });
  // A received email (?mail=id) fills the person once; after the lead is saved the email is saved to it
  const mailId = params.get("mail");
  const mail = useGetInboxMessage(mailId ?? "", { query: { enabled: mailId !== null } });
  const saveMail = useSaveInboxMessage();
  const mailPrefilled = useRef(false);
  const prefilled = useRef(false);

  const form = useForm<Values>({
    initialValues: {
      name: "",
      enquiryTypeId: null,
      description: "",
      siteAddress: "",
      wantedDate: null,
      expectedCloseDate: null,
      customerId: fromCustomer,
      personName: "",
      companyName: "",
      jobTitle: "",
      phone: "",
      email: "",
      sourceId: null,
      sourceDetail: "",
      ownerId: me?.id ?? null,
    },
    validate: {
      name: (value) => (value.trim() === "" ? t("lead.nameRequired") : null),
      enquiryTypeId: (value) => (value === null ? t("lead.enquiryTypeRequired") : null),
      sourceId: (value) => (value === null ? t("lead.sourceRequired") : null),
      ownerId: (value) => (value === null ? t("common.notSet") : null),
      // The fields of a new person are checked only while they are shown
      personName: (value, values) =>
        values.customerId === null && value.trim() === "" ? t("lead.personNameRequired") : null,
      email: (value, values) =>
        values.customerId === null && value.trim() !== "" && !EMAIL.test(value.trim())
          ? t("lead.emailInvalid")
          : null,
      phone: (value, values) =>
        values.customerId === null && !PHONE.test(value) ? t("lead.phoneInvalid") : null,
    },
  });
  const { customerId, sourceId } = form.values;
  const enquiry = poolEnquiry.data;
  useEffect(() => {
    if (enquiry === undefined || prefilled.current) {
      return;
    }
    prefilled.current = true;
    form.setValues({
      enquiryTypeId: enquiry.enquiryType?.id ?? null,
      description: enquiry.message ?? "",
      personName: enquiry.name,
      companyName: enquiry.companyName ?? "",
      phone: enquiry.phone ?? "",
      email: enquiry.email ?? "",
      sourceId: enquiry.source.id,
      sourceDetail: enquiry.sourceDetail ?? "",
    });
  }, [enquiry, form]);
  const received = mail.data;
  useEffect(() => {
    if (received === undefined || mailPrefilled.current) {
      return;
    }
    mailPrefilled.current = true;
    form.setValues({
      name: received.subject ?? "",
      personName: received.fromName ?? "",
      email: received.fromEmail,
      description: (received.body ?? "").slice(0, 4000),
    });
  }, [received, form]);
  const sourceOptions = (sources.data?.items ?? []).map((source) => ({
    value: source.id,
    label: source.name,
  }));
  // A source that was hidden after the enquiry arrived is still the enquiry's source
  if (enquiry && !sourceOptions.some((option) => option.value === enquiry.source.id)) {
    sourceOptions.push({ value: enquiry.source.id, label: enquiry.source.name });
  }
  const chosenSource = sources.data?.items.find((source) => source.id === sourceId);
  const poolClosed = enquiry !== undefined && enquiry.status !== "OPEN";

  // Who the new person turns out to be, while no customer is chosen
  const [matchInput] = useDebouncedValue(
    { email: form.values.email.trim(), phone: form.values.phone.trim() },
    400,
  );
  const matchParams = {
    ...(EMAIL.test(matchInput.email) ? { email: matchInput.email } : {}),
    ...(matchInput.phone.replace(/\D/g, "").length >= MIN_PHONE_DIGITS
      ? { phone: matchInput.phone }
      : {}),
  };
  const match = useMatchCustomer(matchParams, {
    query: { enabled: customerId === null && Object.keys(matchParams).length > 0 },
  });
  const matched = customerId === null ? match.data?.customer : undefined;

  const maySee = useMaySeeLead();
  const create = useCreateLead({
    mutation: {
      onSuccess: (lead) => {
        void refreshLeads(queryClient);
        if (mailId !== null) {
          // Saving the email to the new lead is a second request; when it fails the email stays unsaved in the inbox
          saveMail.mutate(
            { id: mailId, data: { leadId: lead.id } },
            {
              onSettled: () => {
                void refreshInbox(queryClient);
              },
              onError: () => {
                notifications.show({ color: "yellow", message: t("inbox.saveFailed") });
              },
            },
          );
        }
        if (poolId !== null) {
          // The enquiry left the pool
          void queryClient.invalidateQueries({ queryKey: getListPoolEnquiriesQueryKey() });
          void queryClient.invalidateQueries({ queryKey: getGetPoolSummaryQueryKey() });
        }
        if (maySee(lead)) {
          notifications.show({
            color: "green",
            message:
              lead.owner?.id === me?.id
                ? t("lead.createdToast")
                : t("lead.createdFor", { name: lead.owner?.name ?? "" }),
          });
          void navigate(`/leads/${lead.id}`, { replace: true });
        } else {
          notifications.show({
            message: t("lead.addedForColleague", { name: lead.owner?.name ?? "" }),
          });
          void navigate("/leads", { replace: true });
        }
      },
      onError: (error) => {
        const lost = poolId !== null && error instanceof ApiError && error.code === "CONFLICT";
        notifications.show({
          color: "red",
          message: t(lost ? "pool.alreadyHandled" : apiErrorKey(error)),
        });
      },
    },
  });

  const submit = form.onSubmit((values) => {
    if (values.enquiryTypeId === null || values.sourceId === null || values.ownerId === null) {
      return;
    }
    const data: CreateLeadRequest = {
      name: values.name.trim(),
      enquiryTypeId: values.enquiryTypeId,
      description: optional(values.description),
      siteAddress: optional(values.siteAddress),
      wantedDate: values.wantedDate ?? undefined,
      expectedCloseDate: values.expectedCloseDate ?? undefined,
      sourceId: values.sourceId,
      sourceDetail: optional(values.sourceDetail),
      ownerId: values.ownerId,
      ...(poolId !== null ? { poolEnquiryId: poolId } : {}),
      ...(values.customerId !== null
        ? { customerId: values.customerId }
        : {
            person: {
              name: values.personName.trim(),
              companyName: optional(values.companyName),
              jobTitle: optional(values.jobTitle),
              phone: optional(values.phone),
              email: optional(values.email),
            },
          }),
    };
    create.mutate({ data });
  });

  const back = fromCustomer
    ? { to: `/customers/${fromCustomer}`, label: t("customer.back") }
    : poolId !== null
      ? { to: "/pool", label: t("pool.back") }
      : { to: "/leads", label: t("lead.back") };

  return (
    <Stack gap="lg">
      <Anchor component={Link} to={back.to} size="sm">
        <Group gap={4}>
          <ArrowLeft size={14} />
          {back.label}
        </Group>
      </Anchor>
      <Title order={2}>{t("lead.new")}</Title>
      {poolId !== null &&
        (poolEnquiry.isError ? (
          <Alert color="red">{t("pool.notFound")}</Alert>
        ) : poolClosed ? (
          <Alert color="yellow">{t("pool.alreadyHandled")}</Alert>
        ) : (
          <Alert color="blue" title={t("pool.fromPool")}>
            <Text size="sm">{t("pool.fromPoolHint")}</Text>
          </Alert>
        ))}
      <form noValidate onSubmit={submit}>
        <SimpleGrid cols={{ base: 1, md: 3 }} spacing="lg">
          <Stack gap="lg" style={{ gridColumn: "span 2" }}>
            <Card withBorder radius="md" padding="lg">
              <Title order={4}>{t("lead.job")}</Title>
              <Text size="sm" c="dimmed" mb="md">
                {t("lead.projectHint")}
              </Text>
              <Stack gap="sm">
                <TextInput
                  label={t("lead.name")}
                  required
                  maxLength={200}
                  {...form.getInputProps("name")}
                />
                <SimpleGrid cols={{ base: 1, sm: 2 }}>
                  <Select
                    label={t("lead.enquiryType")}
                    required
                    data={(enquiryTypes.data?.items ?? []).map((type) => ({
                      value: type.id,
                      label: type.name,
                    }))}
                    {...selectState(enquiryTypes)}
                    {...form.getInputProps("enquiryTypeId")}
                  />
                  <DateField label={t("lead.wantedDate")} {...form.getInputProps("wantedDate")} />
                </SimpleGrid>
                <SimpleGrid cols={{ base: 1, sm: 2 }}>
                  <TextInput
                    label={t("lead.siteAddress")}
                    maxLength={500}
                    {...form.getInputProps("siteAddress")}
                  />
                  <DateField
                    label={t("lead.closeDate")}
                    {...form.getInputProps("expectedCloseDate")}
                  />
                </SimpleGrid>
                <Textarea
                  label={t("lead.description")}
                  autosize
                  minRows={4}
                  maxLength={4000}
                  {...form.getInputProps("description")}
                />
              </Stack>
            </Card>
            <Card withBorder radius="md" padding="lg">
              <Title order={4} mb="md">
                {t("lead.person")}
              </Title>
              <Stack gap="sm">
                {fromCustomer !== null && initialCustomer.isPending ? null : (
                  <CustomerSelect
                    label={t("lead.customer")}
                    placeholder={t("lead.customerPlaceholder")}
                    initial={
                      initialCustomer.data
                        ? { value: initialCustomer.data.id, label: initialCustomer.data.name }
                        : undefined
                    }
                    value={customerId}
                    onChange={(value) => {
                      form.setFieldValue("customerId", value);
                    }}
                  />
                )}
                {customerId === null && (
                  <>
                    {matched && (
                      <Alert
                        color={matched.mayOpen ? "blue" : "yellow"}
                        icon={<UserCheck size={18} />}
                        title={t("lead.matchTitle", { name: matched.name })}
                      >
                        <Text size="sm">
                          {matched.mayOpen ? t("lead.matchText") : t("lead.matchBlockedText")}
                        </Text>
                      </Alert>
                    )}
                    <SimpleGrid cols={{ base: 1, sm: 2 }}>
                      <TextInput
                        label={t("lead.personName")}
                        required
                        maxLength={200}
                        {...form.getInputProps("personName")}
                      />
                      <TextInput
                        label={t("lead.phone")}
                        type="tel"
                        maxLength={30}
                        {...form.getInputProps("phone")}
                      />
                      <TextInput
                        label={t("lead.company")}
                        maxLength={200}
                        {...form.getInputProps("companyName")}
                      />
                      <TextInput
                        label={t("lead.email")}
                        type="email"
                        maxLength={256}
                        {...form.getInputProps("email")}
                      />
                      <TextInput
                        label={t("lead.jobTitle")}
                        maxLength={100}
                        {...form.getInputProps("jobTitle")}
                      />
                    </SimpleGrid>
                  </>
                )}
              </Stack>
            </Card>
          </Stack>
          <Stack gap="lg">
            <Card withBorder radius="md" padding="lg">
              <Title order={4} mb="md">
                {t("lead.source")}
              </Title>
              <Stack gap="sm">
                <Select
                  label={t("lead.source")}
                  required
                  // An enquiry from the pool keeps its source
                  disabled={poolId !== null}
                  description={poolId !== null ? t("pool.sourceFixed") : undefined}
                  data={sourceOptions}
                  {...selectState(sources)}
                  {...form.getInputProps("sourceId")}
                />
                <TextInput
                  label={t("lead.sourceDetail")}
                  maxLength={300}
                  {...form.getInputProps("sourceDetail")}
                />
                {chosenSource?.thirdParty && (
                  <Alert color="yellow" icon={<TriangleAlert size={18} />}>
                    {t("lead.noticeHint")}
                  </Alert>
                )}
              </Stack>
            </Card>
            <Card withBorder radius="md" padding="lg">
              <Title order={4} mb="md">
                {t("lead.owner")}
              </Title>
              <Stack gap="sm">
                <MemberSelect
                  aria-label={t("lead.owner")}
                  reach="CREATE"
                  value={form.values.ownerId}
                  onChange={(value) => {
                    form.setFieldValue("ownerId", value);
                  }}
                />
                <Button
                  type="submit"
                  fullWidth
                  loading={create.isPending}
                  disabled={poolId !== null && (enquiry === undefined || poolClosed)}
                >
                  {t("lead.create")}
                </Button>
              </Stack>
            </Card>
          </Stack>
        </SimpleGrid>
      </form>
    </Stack>
  );
}
