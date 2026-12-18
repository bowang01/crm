import { Button, Card, Group, Menu, SegmentedControl, Text, Title } from "@mantine/core";
import { ChevronDown, MailOpen, Reply } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate, useParams } from "react-router";
import { useTime } from "../format";
import { isClosedStage, type Links, type Mail, PROJECT_DONE } from "../model";
import { useStore } from "../store";
import { toast } from "../toast";
import {
  EmailLink,
  Muted,
  NameAvatar,
  Notice,
  PageBody,
  PageHeader,
  TextLink,
  useLater,
} from "../ui";

type Filter = "all" | "unread" | "unknown";

/** Finds who wrote an email, by address, among the records the user may see. */
function useSender() {
  const { contacts, leads, projects, emailOwner } = useStore();
  return (mail: Mail) => {
    const same = (email?: string) => email?.toLowerCase() === mail.fromEmail.toLowerCase();
    const contact = contacts.find((c) => same(c.email));
    const related = leads.filter(
      (l) => same(l.email) || (contact !== undefined && l.contactId === contact.id),
    );
    const openLeads = related.filter((l) => !isClosedStage(l.stage));
    const running = projects.filter(
      (x) => x.status !== PROJECT_DONE && related.some((l) => l.projectId === x.id),
    );
    const lead = contact ? undefined : (openLeads[0] ?? related[0]);
    // A contact outside the scope of the user: say only that the address is in use.
    const outOfScope = !contact && Boolean(emailOwner(mail.fromEmail));
    return { contact, lead, openLeads, running, outOfScope, hidden: outOfScope && !lead };
  };
}

export function Inbox() {
  const { t } = useTranslation();
  const { id } = useParams();
  const { mails, readMail, pageState } = useStore();
  const time = useTime();
  const senderOf = useSender();
  const [filter, setFilter] = useState<Filter>("all");

  const open = mails.find((m) => m.id === id);
  const rows = (pageState === "empty" ? [] : mails).filter((m) => {
    if (filter === "unread") return !m.readAt || m.id === id;
    if (filter === "unknown") {
      const { contact, lead, hidden } = senderOf(m);
      return !contact && !lead && !hidden;
    }
    return true;
  });

  const list = (
    <div className="stack">
      <SegmentedControl<Filter>
        fullWidth
        value={filter}
        onChange={setFilter}
        data={(["all", "unread", "unknown"] as const).map((value) => ({
          value,
          label: t(`inbox.${value}`),
        }))}
      />
      {rows.length === 0 ? (
        <Card>
          <Notice title={t("inbox.empty")} />
        </Card>
      ) : (
        <Card component="ul" padding={0} className="mail-list">
          {rows.map((m) => (
            <li key={m.id}>
              <Link
                to={`/inbox/${m.id}`}
                className={[m.id === id && "selected", !m.readAt && "unread"]
                  .filter(Boolean)
                  .join(" ")}
                onClick={() => readMail(m.id)}
              >
                <NameAvatar name={m.fromName} size={36} />
                <div className="mail-preview">
                  <div className="mail-from">
                    <strong>{m.fromName}</strong>
                    <span>{time.dateTime(m.createdAt)}</span>
                  </div>
                  <div className="mail-subject">{m.subject}</div>
                  <div className="mail-snippet">{m.body}</div>
                </div>
              </Link>
            </li>
          ))}
        </Card>
      )}
    </div>
  );

  return (
    <>
      <PageHeader title={t("inbox.title")} />
      <PageBody>
        <div className="inbox">
          {list}
          {open ? (
            <MailView mail={open} />
          ) : (
            <Card>
              <Notice icon={<MailOpen size={24} />} title={t("inbox.choose")} />
            </Card>
          )}
        </div>
      </PageBody>
    </>
  );
}

function MailView({ mail }: { mail: Mail }) {
  const { t } = useTranslation();
  const { accountName, logMail } = useStore();
  const { contact, lead, openLeads, running, outOfScope, hidden } = useSender()(mail);
  const closed = lead !== undefined && isClosedStage(lead.stage);
  const navigate = useNavigate();
  const time = useTime();
  const later = useLater();

  // Where the email can be saved: open work first, then the account.
  const targets: { key: string; label: string; links: Links }[] = [
    ...openLeads.map((l) => ({
      key: l.id,
      label: t("inbox.toLead", { name: l.projectName }),
      links: { leadId: l.id, accountId: l.accountId, contactId: l.contactId },
    })),
    ...running.map((x) => ({
      key: x.id,
      label: t("inbox.toProject", { name: x.name }),
      links: { projectId: x.id, accountId: x.accountId, contactId: contact?.id },
    })),
    ...(contact
      ? [
          {
            key: contact.id,
            label: t("inbox.toAccount", { name: accountName(contact.accountId) || contact.name }),
            links: { accountId: contact.accountId, contactId: contact.id },
          },
        ]
      : []),
  ];
  const save = (key: string) => {
    const target = targets.find((x) => x.key === key);
    if (!target) return;
    logMail(mail, target.links);
    toast.success(t("inbox.saved"));
  };
  // Without access to the contact the lead could not be won later.
  const canCreate = !mail.loggedAt && !outOfScope && (!lead || closed);
  const isKnown = contact !== undefined || lead !== undefined;

  return (
    <Card component="article">
      <Group justify="space-between" mb="md">
        <Title order={2} fz="lg" flex="1 1 200px">
          {mail.subject}
        </Title>
        <Button variant="default" leftSection={<Reply size={16} />} onClick={later}>
          {t("inbox.reply")}
        </Button>
      </Group>
      <Group gap="sm" mb="md">
        <NameAvatar name={mail.fromName} size={42} />
        <Text component="div" size="sm" flex={1}>
          <strong>{mail.fromName}</strong>
          <div>
            <EmailLink email={mail.fromEmail} />
          </div>
        </Text>
        <Text size="sm" c="dimmed">
          {time.dateTime(mail.createdAt)}
        </Text>
      </Group>
      <Card bg="var(--mantine-primary-color-light)" padding="sm" radius="md" shadow="none">
        <Group justify="space-between" gap="xs" fz="sm">
          <span>
            {contact
              ? contact.accountId
                ? t("inbox.customer", {
                    account: accountName(contact.accountId),
                  })
                : t("inbox.enquirer", { name: contact.name })
              : lead
                ? t(
                    lead.stage === "WON"
                      ? "inbox.wonLead"
                      : closed
                        ? "inbox.closedLead"
                        : "inbox.lead",
                    { name: lead.name },
                  )
                : t(hidden ? "inbox.hidden" : "inbox.stranger")}
          </span>
          <Group gap="xs">
            {contact && (
              <TextLink to={`/contacts/${contact.id}`}>{t("inbox.openContact")}</TextLink>
            )}
            {lead && <TextLink to={`/leads/${lead.id}`}>{t("inbox.openLead")}</TextLink>}
            {mail.loggedAt && <Muted>{t("inbox.alreadySaved")}</Muted>}
            {/* Also for a customer, who can ask for something new. */}
            {canCreate && (
              <Button
                size="xs"
                variant={isKnown ? "default" : "filled"}
                onClick={() => navigate(`/leads/new?mail=${mail.id}`)}
              >
                {t("inbox.createLead")}
              </Button>
            )}
            {!mail.loggedAt && targets.length > 0 && (
              <Menu position="bottom-end">
                <Menu.Target>
                  <Button size="xs" variant="default" rightSection={<ChevronDown size={14} />}>
                    {t("inbox.saveTo")}
                  </Button>
                </Menu.Target>
                <Menu.Dropdown>
                  {targets.map(({ key, label }) => (
                    <Menu.Item key={key} onClick={() => save(key)}>
                      {label}
                    </Menu.Item>
                  ))}
                </Menu.Dropdown>
              </Menu>
            )}
          </Group>
        </Group>
      </Card>
      <Text className="mail-body">{mail.body}</Text>
    </Card>
  );
}
