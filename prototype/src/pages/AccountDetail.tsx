import { ActionIcon, Button, Menu, Select, Text } from "@mantine/core";
import { modals } from "@mantine/modals";
import { EllipsisVertical, Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Navigate, useNavigate, useParams } from "react-router";
import { ActionRail, type ActionTarget, InvoicePanel } from "../actions";
import { FilesPanel } from "../files";
import { formatDay, formatMoney, formatWholeMoney, useTime } from "../format";
import { TaskPanel } from "../history";
import { MeetingPanel } from "../meetings";
import { isClosedStage, type Lead, type Project } from "../model";
import { sourceName, userName, useStore } from "../store";
import { toast } from "../toast";
import {
  AccountTag,
  ComebackTag,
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
  ProjectTag,
  StageTag,
  TextLink,
  TopDetails,
} from "../ui";
import { ContactModal, MarketingConsent } from "./Contacts";

/** Old links to an account open the contact. */
export function AccountRedirect() {
  const { id } = useParams();
  const { contacts } = useStore();
  const contact = contacts.find((c) => c.accountId === id);
  return <Navigate replace to={contact ? `/contacts/${contact.id}` : "/contacts"} />;
}

/** The page of a customer: a person with a lead or project. */
export function AccountDetail({ id }: { id: string }) {
  const { t } = useTranslation();
  const {
    accounts,
    contacts,
    projects,
    leads,
    companyOf,
    deleteAccount,
    can,
    setAccountStatus,
    lifecycle,
    accountComeback,
  } = useStore();
  const navigate = useNavigate();
  const time = useTime();
  const [editing, setEditing] = useState(false);

  const account = accounts.find((a) => a.id === id);
  const contact = contacts.find((c) => c.accountId === id);
  if (!account || !contact)
    return <NotFound back={{ to: "/contacts", label: t("nav.contacts") }} />;

  const company = companyOf(contact);
  const back = { to: "/contacts", label: t("nav.contacts") };
  // Open work first, then closed.
  const deals = leads
    .filter((o) => o.accountId === id)
    .sort((a, b) => Number(isClosedStage(a.stage)) - Number(isClosedStage(b.stage)));
  const work = projects.filter((x) => x.accountId === id);
  const openValue = deals
    .filter((o) => !isClosedStage(o.stage))
    .reduce((sum, o) => sum + (o.amount ?? 0), 0);
  const address = [
    account.addressLine1,
    account.suburb,
    [account.city, account.postcode].filter(Boolean).join(" "),
  ]
    .filter(Boolean)
    .join(", ");
  const links = { accountId: id, contactId: contact.id };
  const target: ActionTarget = {
    by: "accountId",
    id,
    links,
    title: account.name,
    person: contact.name,
    phone: contact.phone,
    email: contact.email,
    place: address,
  };

  const confirmDelete = () =>
    modals.openConfirmModal({
      title: t("account.deleteTitle", { name: account.name }),
      children: <Text size="sm">{t("account.deleteText")}</Text>,
      labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
      confirmProps: { color: "red" },
      onConfirm: () => {
        if (deleteAccount(id)) {
          toast.success(t("account.deleted"));
          navigate(back.to);
          return;
        }
        modals.openConfirmModal({
          title: t("account.blockedTitle"),
          children: <Text size="sm">{t("account.blockedText")}</Text>,
          labels: { confirm: t("common.ok"), cancel: "" },
          cancelProps: { display: "none" },
        });
      },
    });

  return (
    <>
      <PageHeader
        back={back}
        title={account.name}
        avatar={<NameAvatar name={account.name} size={40} />}
        subtitle={[contact.title, company].filter(Boolean).join(", ")}
        tags={
          <>
            <AccountTag status={account.status} />
            <ComebackTag value={accountComeback(id)} />
          </>
        }
        actions={
          <>
            <Button
              leftSection={<Plus size={16} />}
              onClick={() => navigate(`/leads/new?account=${id}`)}
            >
              {t("lead.new")}
            </Button>
            <Button variant="default" onClick={() => setEditing(true)}>
              {t("common.edit")}
            </Button>
            {can.delete && (
              <Menu position="bottom-end">
                <Menu.Target>
                  <ActionIcon variant="default" size={36} aria-label={t("common.more")}>
                    <EllipsisVertical size={16} />
                  </ActionIcon>
                </Menu.Target>
                <Menu.Dropdown>
                  <Menu.Item color="red" onClick={confirmDelete}>
                    {t("common.delete")}
                  </Menu.Item>
                </Menu.Dropdown>
              </Menu>
            )}
          </>
        }
      />
      <PageBody>
        <div className="with-rail">
          <div className="stack">
            {contact.privacyNotice === "PENDING" && (
              <PrivacyAlert kind="contacts" id={contact.id} name={contact.name} />
            )}
            <TopDetails
              title={t("account.details")}
              items={[
                [
                  t("common.status"),
                  <Select
                    size="xs"
                    w={150}
                    allowDeselect={false}
                    aria-label={t("common.status")}
                    value={account.status}
                    onChange={(status) => {
                      if (!status) return;
                      setAccountStatus(id, status);
                      toast.success(t("account.statusChanged"));
                    }}
                    data={lifecycle.stages.map((s) => ({ value: s.id, label: s.name }))}
                  />,
                ],
                [t("common.phone"), contact.phone && <PhoneLink phone={contact.phone} />],
                [t("common.email"), contact.email && <EmailLink email={contact.email} />],
                [t("lead.company"), company],
                [t("common.jobTitle"), contact.title],
                [t("common.owner"), <Person name={userName(account.ownerId)} size={20} />],
                [t("account.address"), address],
                [t("account.openQuotes"), openValue > 0 && formatWholeMoney(openValue)],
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
                [t("common.created"), time.date(account.createdAt)],
              ]}
              text={[t("common.remark"), account.remark]}
            />
            <div className="cards">
              <LeadsPanel rows={deals} />
              <ProjectsPanel rows={work} />
              <TaskPanel by="accountId" id={id} links={links} />
              <InvoicePanel target={target} />
              <FilesPanel by="accountId" id={id} links={links} />
              <MeetingPanel
                by="accountId"
                id={id}
                links={links}
                defaults={{
                  title: t("meeting.defaultTitle", { name: account.name }),
                  email: contact.email,
                  place: address,
                }}
              />
            </div>
          </div>
          <ActionRail target={target} />
        </div>
      </PageBody>
      {editing && <ContactModal contact={contact} onClose={() => setEditing(false)} />}
    </>
  );
}

export function LeadsPanel({ rows }: { rows: Lead[] }) {
  const { t } = useTranslation();
  const time = useTime();
  const { me } = useStore();
  return (
    <Panel title={t("account.leads")} count={rows.length}>
      {rows.length === 0 && <Muted>{t("account.noLeads")}</Muted>}
      <ul className="rows">
        {rows.map((o) => (
          <li key={o.id}>
            <div className="row-line">
              <TextLink to={`/leads/${o.id}`}>{o.projectName}</TextLink>
              {o.amount !== undefined && <span className="number">{formatMoney(o.amount)}</span>}
            </div>
            <div className="row-sub">
              <StageTag stage={o.stage} />
              {o.closedAt ? (
                <span>
                  {t("account.closedOn")} {time.date(o.closedAt)}
                </span>
              ) : (
                o.expectedCloseDate && (
                  <span>
                    {t("lead.closeDate")} {formatDay(o.expectedCloseDate)}
                  </span>
                )
              )}
              {o.ownerId !== me.userId && <span>{userName(o.ownerId)}</span>}
            </div>
          </li>
        ))}
      </ul>
    </Panel>
  );
}

export function ProjectsPanel({ rows }: { rows: Project[] }) {
  const { t } = useTranslation();
  return (
    <Panel title={t("project.title")} count={rows.length}>
      {rows.length === 0 && <Muted>{t("project.empty")}</Muted>}
      <ul className="rows">
        {rows.map((x) => (
          <li key={x.id}>
            <div className="row-line">
              <TextLink to={`/projects/${x.id}`}>{x.name}</TextLink>
              <ProjectTag status={x.status} />
            </div>
            {x.dueDate && (
              <div className="row-sub">
                {t("project.due")} {formatDay(x.dueDate)}
              </div>
            )}
          </li>
        ))}
      </ul>
    </Panel>
  );
}
