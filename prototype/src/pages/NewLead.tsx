import { Alert, Button, Select, Text, Textarea, TextInput } from "@mantine/core";
import { useForm } from "@mantine/form";
import { TriangleAlert } from "lucide-react";
import { useTranslation } from "react-i18next";
import { useNavigate, useSearchParams } from "react-router";
import { DateField, opt, useRules } from "../forms";
import { type EnquiryType, type Source } from "../model";
import { enquiryTypeName, enquiryTypeOptions, type NewLeadValues, noticeOf, sourceOptions, userName, useStore } from "../store";
import { toast } from "../toast";
import { EmailLink, EmailTakenAlert, PageBody, PageHeader, Panel, PhoneLink } from "../ui";

/**
 * Opened empty, or filled from an enquiry (?pool=id), an email (?mail=id) a customer (?account=id)
 * or a contact (?contact=id). The first lead of a contact creates the account.
 */
export function NewLead() {
  const { t } = useTranslation();
  const { pool, mails, accounts, contacts, accountName, companyOf, me, createLead, emailOwner } =
    useStore();
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const rules = useRules();

  const enquiry = pool.find((p) => p.id === params.get("pool"));
  const mail = mails.find((m) => m.id === params.get("mail"));
  const back = enquiry
    ? { to: "/pool", label: t("pool.title") }
    : mail
      ? { to: `/inbox/${mail.id}`, label: t("inbox.title") }
      : params.get("account")
        ? { to: `/accounts/${params.get("account")}`, label: t("nav.contacts") }
        : params.get("contact")
          ? { to: `/contacts/${params.get("contact")}`, label: t("nav.contacts") }
          : { to: "/leads", label: t("lead.title") };

  const sender = contacts.find((c) =>
    enquiry
      ? c.id === enquiry.contactId
      : mail
        ? c.email?.toLowerCase() === mail.fromEmail.toLowerCase()
        : c.id === params.get("contact"),
  );
  /** Somebody who only asked something so far. */
  const asker = sender?.accountId ? undefined : sender;
  const customerId = accounts.some((a) => a.id === params.get("account"))
    ? params.get("account")
    : sender?.accountId;

  const prefilled: Partial<NewLeadValues> = enquiry
    ? {
        projectName: [
          enquiry.enquiryType !== "OTHER" && enquiryTypeName(enquiry.enquiryType),
          enquiry.companyName ?? enquiry.name,
        ]
          .filter(Boolean)
          .join(", "),
        enquiryType: enquiry.enquiryType,
        remark: enquiry.message,
        name: enquiry.name,
        companyName: enquiry.companyName,
        phone: enquiry.phone,
        email: enquiry.email,
        source: enquiry.source,
        sourceDetail: enquiry.sourceDetail,
      }
    : mail
      ? {
          projectName: mail.subject,
          remark: mail.body,
          name: mail.fromName,
          email: mail.fromEmail,
          source: "EMAIL",
        }
      : asker
        ? { source: asker.source, sourceDetail: asker.sourceDetail }
        : {};

  const form = useForm({
    initialValues: {
      projectName: prefilled.projectName ?? "",
      enquiryType: (prefilled.enquiryType ?? null) as EnquiryType | null,
      remark: prefilled.remark ?? "",
      siteAddress: "",
      targetDate: null as string | null,
      accountId: customerId ?? null,
      name: asker?.name ?? prefilled.name ?? "",
      companyName: asker?.companyName ?? prefilled.companyName ?? "",
      title: asker?.title ?? "",
      phone: prefilled.phone ?? asker?.phone ?? "",
      email: prefilled.email ?? asker?.email ?? "",
      source: (prefilled.source ?? null) as Source | null,
      sourceDetail: prefilled.sourceDetail ?? "",
      ownerId: me.userId,
    },
    // The fields of a new person are checked only while they are shown.
    validate: {
      projectName: rules.required,
      enquiryType: rules.required,
      name: (value, v) => (v.accountId ? null : rules.required(value)),
      source: rules.required,
    },
  });
  const { accountId, email, source } = form.values;
  const account = accounts.find((a) => a.id === accountId);
  const person = contacts.find((c) => accountId && c.accountId === accountId);
  // When the lead is for another customer than the one who wrote, the description keeps who wrote.
  const writer = enquiry
    ? [enquiry.name, enquiry.phone, enquiry.email]
    : mail && [mail.fromName, mail.fromEmail];
  const askedBy =
    writer && person && person.id !== sender?.id
      ? t("lead.askedBy", { who: writer.filter(Boolean).join(", ") })
      : undefined;

  const taken = person ? undefined : emailOwner(opt(email));
  const match = contacts.find((c) => c.id === taken?.id);

  // The number left with the enquiry can be newer than the one on the contact.
  const phone = (person && person.id === sender?.id && enquiry?.phone) || person?.phone;
  // The role decides for whom somebody creates leads.
  const { activeMembers, can } = useStore();
  const owners = activeMembers.filter(
    (m) =>
      m.userId === me.userId ||
      can.create === "ALL" ||
      (can.create === "TEAM" && m.teamId === me.teamId),
  );

  const submit = form.onSubmit((v) => {
    if (!v.enquiryType || !v.source) return;
    const id = createLead(
      {
        projectName: v.projectName,
        enquiryType: v.enquiryType,
        siteAddress: opt(v.siteAddress),
        targetDate: v.targetDate ?? undefined,
        remark: [opt(v.remark), askedBy].filter(Boolean).join("\n") || undefined,
        accountId: v.accountId ?? undefined,
        companyName: account ? companyOf({ accountId: account.id }) : opt(v.companyName),
        ...(person
          ? {
              contactId: person.id,
              name: person.name,
              title: person.title,
              phone,
              email: person.email,
            }
          : {
              contactId: asker && asker.name === v.name ? asker.id : undefined,
              name: v.name,
              title: opt(v.title),
              phone: opt(v.phone),
              email: opt(v.email),
            }),
        source: v.source,
        sourceDetail: opt(v.sourceDetail),
        ownerId: v.ownerId,
      },
      { poolId: enquiry?.id, mailId: mail?.id },
    );
    toast.success(
      v.ownerId === me.userId
        ? t("lead.created")
        : t("lead.createdFor", { name: userName(v.ownerId) }),
    );
    navigate(`/leads/${id}`, { replace: true });
  });

  return (
    <>
      <PageHeader back={back} title={t("lead.new")} />
      <PageBody>
        <form noValidate onSubmit={(e) => e.preventDefault()}>
          <div className="detail-grid">
            <div className="stack">
              <Panel title={t("lead.projectSection")}>
                <p className="hint">{t("lead.projectHint")}</p>
                <div className="fields">
                  <TextInput
                    label={t("project.name")}
                    required
                    maxLength={200}
                    {...form.getInputProps("projectName")}
                  />
                  <div className="two-columns">
                    <Select
                      label={t("enquiryType.label")}
                      required
                      data={enquiryTypeOptions("entry")}
                      {...form.getInputProps("enquiryType")}
                    />
                    <DateField label={t("lead.targetDate")} {...form.getInputProps("targetDate")} />
                  </div>
                  <TextInput
                    label={t("lead.siteAddress")}
                    maxLength={300}
                    {...form.getInputProps("siteAddress")}
                  />
                  <Textarea
                    label={t("lead.needs")}
                    autosize
                    minRows={4}
                    {...form.getInputProps("remark")}
                  />
                </div>
              </Panel>
              {taken && (
                <EmailTakenAlert
                  email={email}
                  match={match}
                  text={match ? t("win.matchText") : t("lead.blockedText")}
                  onUse={match && (() => form.setFieldValue("accountId", match.accountId ?? null))}
                />
              )}
              <Panel title={t("lead.contactSection")}>
                <div className="fields">
                  <div className="two-columns">
                    <Select
                      clearable
                      searchable
                      label={t("lead.customer")}
                      placeholder={t("lead.newCustomer")}
                      nothingFoundMessage={t("nav.noResults")}
                      data={accounts.map((a) => ({ value: a.id, label: accountName(a.id) }))}
                      {...form.getInputProps("accountId")}
                    />
                  </div>
                  {person ? (
                    <div>
                      <div className="row-sub">
                        <PhoneLink phone={phone} />
                        <EmailLink email={person.email} />
                      </div>
                      {askedBy && (
                        <Text size="sm" c="dimmed" mt="xs">
                          {t("lead.askedByHint", { text: askedBy })}
                        </Text>
                      )}
                    </div>
                  ) : (
                    <div className="two-columns">
                      <TextInput
                        label={t("common.name")}
                        required
                        maxLength={200}
                        {...form.getInputProps("name")}
                      />
                      <TextInput
                        label={t("common.phone")}
                        type="tel"
                        maxLength={30}
                        {...form.getInputProps("phone")}
                      />
                      <TextInput
                        label={t("account.companyOptional")}
                        maxLength={200}
                        {...form.getInputProps("companyName")}
                      />
                      <TextInput
                        label={t("common.email")}
                        type="email"
                        maxLength={256}
                        {...form.getInputProps("email")}
                      />
                      <TextInput
                        label={t("common.jobTitle")}
                        maxLength={100}
                        {...form.getInputProps("title")}
                      />
                    </div>
                  )}
                </div>
              </Panel>
            </div>
            <div className="stack">
              <Panel title={t("common.source")}>
                <div className="fields">
                  {/* The source says where the data came from, so it is fixed for enquiries and emails. */}
                  <Select
                    label={t("common.source")}
                    required
                    disabled={Boolean(enquiry ?? mail)}
                    data={sourceOptions("entry")}
                    {...form.getInputProps("source")}
                  />
                  <TextInput
                    label={t("lead.sourceDetail")}
                    disabled={Boolean(enquiry)}
                    maxLength={300}
                    {...form.getInputProps("sourceDetail")}
                  />
                  {source && noticeOf(source) === "PENDING" && (
                    <Alert color="yellow" icon={<TriangleAlert />}>
                      {t("lead.noticeHint")}
                    </Alert>
                  )}
                </div>
              </Panel>
              <Panel title={t("common.owner")}>
                <div className="fields">
                  <Select
                    aria-label={t("common.owner")}
                    allowDeselect={false}
                    disabled={owners.length < 2}
                    data={owners.map((m) => ({ value: m.userId, label: userName(m.userId) }))}
                    {...form.getInputProps("ownerId")}
                  />
                  {/* Not a submit button: Enter in a field must not trigger this. */}
                  <Button fullWidth onClick={() => submit()}>
                    {t("lead.create")}
                  </Button>
                </div>
              </Panel>
            </div>
          </div>
        </form>
      </PageBody>
    </>
  );
}
