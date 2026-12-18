import { Badge, Button, Select, TextInput } from "@mantine/core";
import { useForm } from "@mantine/form";
import { Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate, useParams } from "react-router";
import { FormModal, opt, useRules } from "../forms";
import { useTime } from "../format";
import { ActionRail } from "../actions";
import { TaskPanel } from "../history";
import { MeetingPanel } from "../meetings";
import { type Channel, type Contact, type Source } from "../model";
import { enquiryTypeName, sourceName, sourceOptions, userName, useStore } from "../store";
import { toast } from "../toast";
import {
  EmailLink,
  Muted,
  NameAvatar,
  NotFound,
  PageBody,
  PageHeader,
  Panel,
  Person,
  PhoneLink,
  PrivacyAlert,
  PrivacyStatus,
  TopDetails,
} from "../ui";
import { AccountDetail } from "./AccountDetail";

/** Consent is given, and withdrawn, per channel. */
export function MarketingConsent({ contact, channel }: { contact: Contact; channel: Channel }) {
  const { t } = useTranslation();
  const { setConsent } = useStore();
  const value = contact.consent?.[channel];
  const next = value === "SUBSCRIBED" ? "UNSUBSCRIBED" : "SUBSCRIBED";
  return (
    <>
      {t(`marketing.${value ?? "NOT_ASKED"}`)}{" "}
      <Button
        variant="subtle"
        size="compact-xs"
        onClick={() => {
          setConsent(contact.id, channel, next);
          toast.success(t(`marketing.set_${next}`));
        }}
      >
        {t(`marketing.to_${next}`)}
      </Button>
    </>
  );
}

export function ContactDetail() {
  const { t } = useTranslation();
  const { id = "" } = useParams();
  const { contacts, pool } = useStore();
  const navigate = useNavigate();
  const time = useTime();
  const [editing, setEditing] = useState(false);

  const back = { to: "/contacts", label: t("nav.contacts") };
  const contact = contacts.find((c) => c.id === id);
  if (!contact) return <NotFound back={back} />;

  // With a lead or project, the same page shows the work as well.
  if (contact.accountId) return <AccountDetail id={contact.accountId} />;

  const links = { contactId: id };
  const enquiries = pool.filter((p) => p.contactId === id);

  return (
    <>
      <PageHeader
        back={back}
        title={contact.name}
        avatar={<NameAvatar name={contact.name} size={40} />}
        subtitle={[contact.title, contact.companyName]
          .filter((x) => x && x !== contact.name)
          .join(", ")}
        tags={<Badge color="gray">{t("contact.enquiryOnly")}</Badge>}
        actions={
          <>
            <Button
              leftSection={<Plus size={16} />}
              onClick={() =>
                navigate(
                  enquiries[0] ? `/leads/new?pool=${enquiries[0].id}` : `/leads/new?contact=${id}`,
                )
              }
            >
              {t("lead.new")}
            </Button>
            <Button variant="default" onClick={() => setEditing(true)}>
              {t("common.edit")}
            </Button>
          </>
        }
      />
      <PageBody>
        <div className="with-rail">
          <div className="stack">
            {contact.privacyNotice === "PENDING" && (
              <PrivacyAlert kind="contacts" id={id} name={contact.name} />
            )}
            <TopDetails
              title={t("contact.details")}
              items={[
                [t("common.jobTitle"), contact.title],
                [t("lead.company"), contact.companyName],
                [t("common.phone"), contact.phone && <PhoneLink phone={contact.phone} />],
                [t("common.email"), contact.email && <EmailLink email={contact.email} />],
                [
                  t("common.owner"),
                  contact.ownerId ? (
                    <Person name={userName(contact.ownerId)} size={20} />
                  ) : (
                    t("contact.nobody")
                  ),
                ],
                [
                  t("common.source"),
                  [sourceName(contact.source), contact.sourceDetail].filter(Boolean).join(", "),
                ],
                [
                  t("contact.marketing_EMAIL"),
                  <MarketingConsent contact={contact} channel="EMAIL" />,
                ],
                [t("contact.marketing_SMS"), <MarketingConsent contact={contact} channel="SMS" />],
                [
                  t("privacy.label"),
                  <PrivacyStatus
                    notice={contact.privacyNotice}
                    notifiedAt={contact.privacyNotifiedAt}
                  />,
                ],
                [
                  t("enquiryType.label"),
                  contact.enquiryType && enquiryTypeName(contact.enquiryType),
                ],
                [t("contact.asked"), time.date(contact.createdAt)],
              ]}
            />
            <div className="cards">
              <Panel title={t("contact.enquiries")} count={enquiries.length}>
                {enquiries.length === 0 && <Muted>{t("contact.noEnquiries")}</Muted>}
                <ul className="rows">
                  {enquiries.map((p) => (
                    <li key={p.id}>
                      <div className="row-line">
                        <strong>{enquiryTypeName(p.enquiryType)}</strong>
                        <Button
                          size="compact-sm"
                          variant="light"
                          onClick={() => navigate(`/leads/new?pool=${p.id}`)}
                        >
                          {t("pool.createLead")}
                        </Button>
                      </div>
                      <div className="row-sub">{time.dateTime(p.createdAt)}</div>
                      <p className="entry-text">{p.message}</p>
                    </li>
                  ))}
                </ul>
              </Panel>
              <TaskPanel by="contactId" id={id} links={links} />
              <MeetingPanel
                by="contactId"
                id={id}
                links={links}
                defaults={{
                  title: t("meeting.defaultTitle", { name: contact.name }),
                  email: contact.email,
                }}
              />
            </div>
          </div>
          <ActionRail
            target={{
              by: "contactId",
              id,
              links,
              title: contact.name,
              person: contact.name,
              phone: contact.phone,
              email: contact.email,
            }}
          />
        </div>
      </PageBody>
      {editing && <ContactModal contact={contact} onClose={() => setEditing(false)} />}
    </>
  );
}

/** Edits a contact, with or without an account, or adds one. */
export function ContactModal(props: {
  contact?: Contact;
  /** Filled in for a new contact. */
  companyName?: string;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const { saveContact } = useStore();
  const navigate = useNavigate();
  const rules = useRules();
  const { contact, onClose } = props;
  const form = useForm({
    initialValues: {
      companyName: contact?.companyName ?? props.companyName ?? "",
      name: contact?.name ?? "",
      title: contact?.title ?? "",
      phone: contact?.phone ?? "",
      email: contact?.email ?? "",
      source: (contact?.source ?? null) as Source | null,
    },
    validate: {
      name: rules.required,
      source: rules.required,
    },
  });

  return (
    <FormModal
      title={contact ? t("contact.edit") : t("contact.new")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ companyName, name, title, phone, email, source }) => {
        if (!source) return;
        const id = saveContact(contact?.id, {
          companyName: opt(companyName.trim()),
          name,
          title: opt(title),
          phone: opt(phone),
          email: opt(email),
          source,
        });
        toast.success(t("contact.saved"));
        onClose();
        if (!contact && !props.companyName) navigate(`/contacts/${id}`);
      })}
    >
      <TextInput
        label={t("common.name")}
        required
        data-autofocus
        maxLength={200}
        {...form.getInputProps("name")}
      />
      <TextInput
        label={t("account.companyOptional")}
        maxLength={200}
        {...form.getInputProps("companyName")}
      />
      <TextInput label={t("common.jobTitle")} maxLength={100} {...form.getInputProps("title")} />
      <TextInput
        label={t("common.phone")}
        type="tel"
        maxLength={30}
        {...form.getInputProps("phone")}
      />
      <TextInput
        label={t("common.email")}
        type="email"
        maxLength={256}
        {...form.getInputProps("email")}
      />
      {!contact && (
        <Select
          label={t("common.source")}
          required
          data={sourceOptions("entry")}
          {...form.getInputProps("source")}
        />
      )}
    </FormModal>
  );
}
