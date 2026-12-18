import { Button, SegmentedControl, Select, TextInput } from "@mantine/core";
import { useForm } from "@mantine/form";
import { Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate, useParams } from "react-router";
import { DateField, FormModal, useRules } from "../forms";
import { formatDay, formatMoney, useTime } from "../format";
import { TaskPanel } from "../history";
import { type Project, PROJECT_DONE, type ProjectStatus } from "../model";
import { enquiryTypeName, userName, useStore } from "../store";
import { ActionRail, type ActionTarget, InvoicePanel } from "../actions";
import { FilesPanel } from "../files";
import { MeetingPanel } from "../meetings";
import { QuotePanel } from "../quotes";
import { ChecklistPanel, ReviewPanel } from "../service";
import { toast } from "../toast";
import {
  AccountLink,
  EmailLink,
  NotFound,
  PageBody,
  PageHeader,
  Person,
  PhoneLink,
  ProjectTag,
  RecordList,
  SearchInput,
  TextLink,
  TopDetails,
  useLater,
} from "../ui";
import { ProjectBoard } from "./ProjectBoard";

export function DueDate({ project }: { project: Project }) {
  const time = useTime();
  if (!project.dueDate) return null;
  const overdue = project.status !== PROJECT_DONE && project.dueDate < time.today();
  return <span className={overdue ? "overdue" : undefined}>{formatDay(project.dueDate)}</span>;
}

export function ProjectList() {
  const { t } = useTranslation();
  const { projectStages, projects, accountName, pageState } = useStore();
  const [search, setSearch] = useState("");
  const [status, setStatus] = useState<ProjectStatus | null>(null);
  const [board, setBoard] = useState(true);
  const [creating, setCreating] = useState(false);

  const term = search.trim().toLowerCase();
  const rows = projects.filter(
    (p) =>
      (!status || p.status === status) &&
      [p.name, accountName(p.accountId)].some((v) => v.toLowerCase().includes(term)),
  );

  const filters = (
    <>
      <SearchInput label={t("project.search")} value={search} onChange={setSearch} />
      {!board && (
        <Select
          clearable
          placeholder={t("common.status")}
          aria-label={t("common.status")}
          value={status}
          onChange={setStatus}
          data={projectStages.map((s) => ({ value: s.id, label: s.name }))}
        />
      )}
      <SegmentedControl
        className="view-switch"
        aria-label={t("lead.view")}
        value={board ? "board" : "table"}
        onChange={(view) => {
          setBoard(view === "board");
          setStatus(null);
        }}
        data={[
          { value: "board", label: t("lead.board") },
          { value: "table", label: t("lead.table") },
        ]}
      />
    </>
  );

  return (
    <>
      <PageHeader
        title={t("project.title")}
        actions={
          <Button leftSection={<Plus size={16} />} onClick={() => setCreating(true)}>
            {t("project.new")}
          </Button>
        }
      />
      <PageBody>
        {board ? (
          <>
            <div className="filters">{filters}</div>
            <ProjectBoard rows={pageState === "empty" ? [] : rows} />
          </>
        ) : (
          <RecordList
            toolbar={filters}
            rows={rows}
            empty={t("project.empty")}
            filtered={Boolean(term || status)}
            onClearFilters={() => {
              setSearch("");
              setStatus(null);
            }}
            columns={[
              {
                key: "name",
                title: t("common.name"),
                render: (p) => <TextLink to={`/projects/${p.id}`}>{p.name}</TextLink>,
                sorter: (a, b) => a.name.localeCompare(b.name),
                width: "30%",
              },
              {
                key: "account",
                title: t("customers.one"),
                render: (p) => <AccountLink id={p.accountId} />,
                width: "26%",
              },
              {
                key: "status",
                title: t("common.status"),
                render: (p) => <ProjectTag status={p.status} />,
              },
              {
                key: "due",
                title: t("project.due"),
                render: (p) => <DueDate project={p} />,
                sorter: (a, b) => (a.dueDate ?? "").localeCompare(b.dueDate ?? ""),
              },
              {
                key: "owner",
                title: t("common.owner"),
                render: (p) => <Person name={userName(p.ownerId)} size={26} />,
              },
            ]}
          />
        )}
      </PageBody>
      {creating && <ProjectModal onClose={() => setCreating(false)} />}
    </>
  );
}

export function ProjectDetail() {
  const { t } = useTranslation();
  const { id = "" } = useParams();
  const { contacts, projects, leads, accountName, projectStages, setProjectStatus } =
    useStore();
  const time = useTime();
  const later = useLater();

  const back = { to: "/projects", label: t("project.title") };
  const project = projects.find((p) => p.id === id);
  if (!project) return <NotFound back={back} />;
  const lead = leads.find((l) => l.id === project.leadId);
  const contact =
    contacts.find((c) => c.id === lead?.contactId) ??
    contacts.find((c) => c.accountId === project.accountId);
  const links = { projectId: id, accountId: project.accountId, contactId: contact?.id };

  const target: ActionTarget = {
    by: "projectId",
    id,
    links,
    title: project.name,
    person: contact?.name,
    phone: contact?.phone,
    email: contact?.email,
    amount: project.amount,
    place: project.siteAddress,
  };

  return (
    <>
      <PageHeader
        back={back}
        title={project.name}
        tags={<ProjectTag status={project.status} />}
        subtitle={accountName(project.accountId)}
        actions={
          <>
            <Select
              aria-label={t("common.status")}
              value={project.status}
              allowDeselect={false}
              w={160}
              onChange={(status) => {
                if (!status) return;
                setProjectStatus(id, status);
                toast.success(
                  t("project.statusChanged", {
                    status: projectStages.find((s) => s.id === status)?.name ?? "",
                  }),
                );
              }}
              data={projectStages.map((s) => ({ value: s.id, label: s.name }))}
            />
            <Button variant="default" onClick={later}>
              {t("common.edit")}
            </Button>
          </>
        }
      />
      <PageBody>
        <div className="with-rail">
          <div className="stack">
            <TopDetails
              title={t("project.details")}
              items={[
                [t("customers.one"), <AccountLink id={project.accountId} />],
                [t("common.phone"), contact?.phone && <PhoneLink phone={contact.phone} />],
                [t("common.email"), contact?.email && <EmailLink email={contact.email} />],
                [t("common.owner"), <Person name={userName(project.ownerId)} size={20} />],
                [t("project.amount"), project.amount !== undefined && formatMoney(project.amount)],
                [t("project.start"), project.startDate && formatDay(project.startDate)],
                [t("project.due"), project.dueDate && <DueDate project={project} />],
                [
                  t("enquiryType.label"),
                  project.enquiryType && enquiryTypeName(project.enquiryType),
                ],
                [t("lead.siteAddress"), project.siteAddress],
                [
                  t("project.lead"),
                  lead && <TextLink to={`/leads/${lead.id}`}>{lead.projectName}</TextLink>,
                ],
                [t("common.created"), time.date(project.createdAt)],
              ]}
              text={[t("lead.needs"), project.description]}
            />
            <div className="cards">
              <TaskPanel by="projectId" id={id} links={links} />
              <ChecklistPanel projectId={id} />
              <FilesPanel by="projectId" id={id} links={links} />
              <MeetingPanel
                by="projectId"
                id={id}
                links={links}
                defaults={{
                  title: t("meeting.defaultTitle", { name: project.name }),
                  place: project.siteAddress,
                }}
              />
              <QuotePanel by="projectId" id={id} />
              <InvoicePanel target={target} />
              <ReviewPanel projectId={id} />
            </div>
          </div>
          <ActionRail target={target} />
        </div>
      </PageBody>
    </>
  );
}

/** For work that did not start as a lead. */
export function ProjectModal(props: { onClose: () => void }) {
  const { t } = useTranslation();
  const { accounts, contacts, accountName, createProject } = useStore();
  const navigate = useNavigate();
  const rules = useRules();
  const form = useForm({
    initialValues: {
      name: "",
      customer: null as string | null,
      startDate: null as string | null,
      dueDate: null as string | null,
    },
    validate: { name: rules.required, customer: rules.required },
  });

  return (
    <FormModal
      title={t("project.new")}
      onClose={props.onClose}
      onSubmit={form.onSubmit(({ name, customer, startDate, dueDate }) => {
        if (!customer) return;
        const isAccount = accounts.some((a) => a.id === customer);
        const id = createProject(isAccount ? { accountId: customer } : { contactId: customer }, {
          name,
          startDate: startDate ?? undefined,
          dueDate: dueDate ?? undefined,
        });
        toast.success(t("project.created"));
        props.onClose();
        navigate(`/projects/${id}`);
      })}
    >
      <TextInput
        label={t("project.name")}
        required
        data-autofocus
        maxLength={200}
        {...form.getInputProps("name")}
      />
      <Select
        label={t("customers.one")}
        required
        searchable
        nothingFoundMessage={t("nav.noResults")}
        description={t("project.accountHint")}
        data={[
          {
            group: t("customers.title"),
            items: accounts.map((a) => ({ value: a.id, label: accountName(a.id) })),
          },
          {
            group: t("contact.enquiryOnly"),
            items: contacts
              .filter((c) => !c.accountId)
              .map((c) => ({
                value: c.id,
                label: [c.name, c.companyName].filter(Boolean).join(", "),
              })),
          },
        ]}
        {...form.getInputProps("customer")}
      />
      <div className="two-columns">
        <DateField
          label={t("project.start")}
          maxDate={form.values.dueDate ?? undefined}
          {...form.getInputProps("startDate")}
        />
        <DateField
          label={t("project.due")}
          minDate={form.values.startDate ?? undefined}
          {...form.getInputProps("dueDate")}
        />
      </div>
    </FormModal>
  );
}
