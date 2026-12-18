import { setGstRate } from "./format";
import dayjs from "dayjs";
import { createContext, type ReactNode, useContext, useMemo, useRef, useState } from "react";
import { PERSONAS, seed, TENANTS } from "./data";
import {
  type Account,
  type Activity,
  type Contact,
  type Db,
  type Channel,
  isClosedStage,
  isMobile,
  isSamePerson,
  type Marketing,
  type Period,
  PERIODS,
  type Lead,
  type Lifecycles,
  PROJECT_DONE,
  type Comeback,
  comebackOf,
  type Links,
  type Membership,
  type Campaign,
  type Invoice,
  type ChecklistItem,
  type Mail,
  type MessageTemplate,
  type Quote,
  quoteTotal,
  type StoredFile,
  type Meeting,
  type Project,
  type ProjectStatus,
  type Segment,
  type SegmentRule,
  type Owned,
  type Stage,
  type Billing,
  type EnquiryTypeDef,
  type LeadSource,
  type Profile,
  type QuotePackage,
  type Service,
  type PrivacyNotice,
  type Role,
  type RoleRules,
  type Task,
  type User,
} from "./model";

// Stands in for the backend: everything lives in the browser, with the same scope rules.

export type PageState = "normal" | "loading" | "empty" | "error";

interface Session {
  userId: string;
  tenantId: string;
}

export interface WinInput {
  amount: number;
  project: { name: string; dueDate?: string };
}
export type NewLeadValues = Pick<
  Lead,
  | "projectName"
  | "enquiryType"
  | "siteAddress"
  | "targetDate"
  | "remark"
  | "name"
  | "companyName"
  | "title"
  | "phone"
  | "email"
  | "source"
  | "sourceDetail"
  | "ownerId"
  | "accountId"
  | "contactId"
>;
const STORAGE_KEY = "crm-prototype-v22";
const FIRST_SESSION: Session = { userId: PERSONAS[0]!, tenantId: TENANTS[0]!.id };

function load(): { db: Db; session: Session } {
  try {
    const saved = localStorage.getItem(STORAGE_KEY);
    if (saved) return JSON.parse(saved);
  } catch {
    // Storage blocked or damaged: start with fresh data.
  }
  return { db: seed(), session: FIRST_SESSION };
}

/** The users of the current data, so that userName also works outside components. */
let directory: User[] = [];
/** The lead sources of the current business, for the same reason. */
let sourceDirectory: LeadSource[] = [];
let enquiryTypeDirectory: EnquiryTypeDef[] = [];

const nowIso = () => new Date().toISOString();
// crypto.randomUUID needs HTTPS, which a phone on the local network does not have.
const newId = () => `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 8)}`;
const byNewest = (a: { createdAt: string }, b: { createdAt: string }) =>
  b.createdAt.localeCompare(a.createdAt);

const membershipIn = (d: Db, s: Session): Membership =>
  d.memberships.find((m) => m.userId === s.userId && m.tenantId === s.tenantId)!;

const find = <T extends { id: string }>(rows: T[], id: string): T => {
  const row = rows.find((r) => r.id === id);
  if (!row) throw new Error(`Row ${id} is missing`);
  return row;
};

function useStoreValue() {
  const [initial] = useState(load);
  const [db, setDb] = useState(initial.db);
  const [session, setSession] = useState(initial.session);
  const [pageState, setPageState] = useState<PageState>("normal");
  const latest = useRef(initial);

  const commit = (next: Partial<{ db: Db; session: Session }>) => {
    latest.current = { ...latest.current, ...next };
    setDb(latest.current.db);
    setSession(latest.current.session);
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(latest.current));
    } catch {
      // Storage blocked: the prototype still works until the page is reloaded.
    }
  };
  const change = <T,>(edit: (draft: Db) => T): T => {
    const draft = structuredClone(latest.current.db);
    const result = edit(draft);
    commit({ db: draft });
    return result;
  };

  directory = db.users;
  sourceDirectory = db.sources[session.tenantId]!;
  enquiryTypeDirectory = db.enquiryTypes[session.tenantId]!;
  setGstRate(db.profiles[session.tenantId]!.gstRegistered ? 0.15 : 0);
  const me = membershipIn(db, session);
  const isActive = (m: Membership) => m.status === "ACTIVE";
  /** Adds the row to a list of the tenant when it is new. */
  const saveIn = <T extends { id: string }>(lists: Record<string, T[]>, row: T) => {
    const rows = lists[session.tenantId]!;
    const old = rows.find((r) => r.id === row.id);
    if (old) Object.assign(old, row);
    else rows.push({ ...row, id: newId() });
  };
  const deleteIn = <T extends { id: string }>(lists: Record<string, T[]>, id: string) => {
    lists[session.tenantId] = lists[session.tenantId]!.filter((r) => r.id !== id);
  };
  const memberOf = (d: Db, userId: string) =>
    membershipIn(d, { userId, tenantId: session.tenantId });

  const view = useMemo(() => {
    const inTenant = (r: { tenantId: string; deletedAt?: string }) =>
      r.tenantId === session.tenantId && !r.deletedAt;
    const roleOf = (m: Membership) => db.roles[m.tenantId]!.find((r) => r.id === m.role)!;
    const visibleTo = (who: Membership) => (r: Owned) =>
      inTenant(r) &&
      (roleOf(who).scope === "ALL" ||
        r.ownerId === who.userId ||
        (roleOf(who).scope === "TEAM" && r.teamId !== undefined && r.teamId === who.teamId));
    const visible = visibleTo(me);
    const contactByAccount = new Map(db.contacts.map((c) => [c.accountId, c]));
    const contactById = new Map(db.contacts.map((c) => [c.id, c]));
    const accounts = db.accounts;
    /** Until there is an account, a contact belongs to nobody and everyone can follow up. */
    const contactVisible = (c: Contact) => visible(c) || (inTenant(c) && !c.accountId);
    const isCustomer = (c: Contact) => c.accountId !== undefined;
    const openIds = new Set(
      [
        ...[...db.leads, ...db.projects, ...db.accounts].filter(visible),
        ...db.contacts.filter(contactVisible),
      ]
        .map((r) => r.id),
    );
    /**
     * Whoever may open a record also sees what colleagues added to it. Rows of a lead or project
     * follow that lead or project, not the account.
     */
    const related = (r: Owned & Links) =>
      visible(r) ||
      (inTenant(r) &&
        (r.leadId || r.projectId
          ? openIds.has(r.leadId ?? "") || openIds.has(r.projectId ?? "")
          : openIds.has(r.accountId ?? "") || openIds.has(r.contactId ?? "")));
    const lifecycles = db.lifecycles[session.tenantId]!;
    const lifecycle = lifecycles.account;
    const leadStages = lifecycles.lead;
    const projectStages = lifecycles.project;
    const openStages = leadStages.filter((s) => !isClosedStage(s.id));
    /** Winning comes after the last open stage. */
    const nextStage = (stage: Stage): Stage | undefined =>
      isClosedStage(stage)
        ? undefined
        : (openStages[openStages.findIndex((s) => s.id === stage) + 1]?.id ?? "WON");
    const stageName = (id: Stage) => leadStages.find((s) => s.id === id)?.name ?? "";
    const leadComeback = (lead: Lead): Comeback | undefined => {
      const value = comebackOf(lead, db);
      return value && lifecycle.labels[value] ? value : undefined;
    };
    /** The label of the latest lead that has one. */
    const accountComeback = (accountId: string) =>
      db.leads
        .filter((l) => inTenant(l) && l.accountId === accountId)
        .sort(byNewest)
        .map(leadComeback)
        .find(Boolean);
    const isIn = (period: Period, date?: string) => {
      const months = dayjs().diff(date, "month", true);
      return Boolean(date) && months >= PERIODS[period][0] && months < PERIODS[period][1];
    };
    const inSegment = (rule: SegmentRule, c: Contact) => {
      const account = accounts.find((a) => a.id === c.accountId);
      const work = db.projects.filter(
        (p) => c.accountId && p.accountId === c.accountId && !p.deletedAt,
      );
      const lastCompleted = work
        .filter((p) => p.status === PROJECT_DONE)
        .map((p) => p.completedAt ?? p.dueDate ?? p.createdAt)
        .sort()
        .at(-1);
      const asked = db.leads.filter((l) => l.contactId === c.id && !l.deletedAt);
      return (
        (rule.who === "EVERYONE" || isCustomer(c) === (rule.who === "CUSTOMERS")) &&
        (!rule.accountStatus || account?.status === rule.accountStatus) &&
        (!rule.comeback || (account && accountComeback(account.id)) === rule.comeback) &&
        (!rule.completed || isIn(rule.completed, lastCompleted)) &&
        (!rule.since || isIn(rule.since, c.createdAt)) &&
        (!rule.source || c.source === rule.source) &&
        (!rule.enquiryType ||
          [c, ...asked, ...work].some((x) => x.enquiryType === rule.enquiryType)) &&
        (!rule.city || account?.city === rule.city)
      );
    };
    const members = db.memberships.filter((m) => m.tenantId === session.tenantId);
    return {
      /** Everybody in this business, also invited and deactivated people. */
      members,
      /** The people who can own records and get work. */
      activeMembers: members.filter((m) => m.status === "ACTIVE"),
      teams: db.teams.filter((x) => x.tenantId === session.tenantId),
      users: db.users,
      roles: db.roles[session.tenantId]!,
      sources: db.sources[session.tenantId]!,
      enquiryTypes: db.enquiryTypes[session.tenantId]!,
      services: db.services[session.tenantId]!,
      packages: db.packages[session.tenantId]!,
      billing: db.billing[session.tenantId]!,
      /** How many leads, projects, contacts and enquiries have an enquiry type. */
      enquiryTypeUse: (id: string) =>
        [...db.leads, ...db.projects, ...db.contacts, ...db.pool].filter(
          (x) => inTenant(x) && x.enquiryType === id,
        ).length,
      /** How many leads, contacts and enquiries came from a source. */
      sourceUse: (id: string) =>
        [...db.leads, ...db.contacts, ...db.pool].filter((x) => inTenant(x) && x.source === id)
          .length,
      roleOf,
      /** What the user may do. */
      can: roleOf(me),
      /** What a member still has to do, also when the user cannot open those records. */
      workOf: (userId: string) => {
        const own = (x: Owned) => inTenant(x) && x.ownerId === userId;
        const tasks = db.tasks.filter((x) => own(x) && x.status === "OPEN").length;
        return {
          leads: db.leads.filter((x) => own(x) && !isClosedStage(x.stage)).length,
          projects: db.projects.filter((x) => own(x) && x.status !== PROJECT_DONE).length,
          accounts: db.accounts.filter(own).length,
          tasks,
          hasAny:
            tasks > 0 ||
            [...db.leads, ...db.projects, ...db.accounts, ...db.campaigns].some(own) ||
            db.meetings.some((x) => own(x) && !x.isDone),
        };
      },
      memberships: db.memberships,
      lifecycle,
      leadStages,
      openStages,
      nextStage,
      stageName,
      projectStages,
      leadComeback,
      accountComeback,
      leads: db.leads.filter(visible).sort(byNewest),
      isCustomer,
      accounts: accounts.filter(visible).sort((a, b) => a.name.localeCompare(b.name)),
      contacts: db.contacts.filter(contactVisible),
      stageChanges: db.stageChanges.filter(inTenant),
      pool: db.pool.filter(inTenant).sort(byNewest),
      mails: db.mails.filter((m) => inTenant(m) && m.userId === me.userId).sort(byNewest),
      projects: db.projects.filter(visible).sort(byNewest),
      segments: db.segments.filter(inTenant),
      campaigns: db.campaigns.filter(visible).sort(byNewest),
      /** Who a rule reaches: people the campaign owner may see, and only with consent. */
      audience: (rule: SegmentRule, ownerId: string) => {
        const ownerSees = visibleTo(
          membershipIn(db, { userId: ownerId, tenantId: session.tenantId }),
        );
        const matched = db.contacts.filter(
          (c) => (ownerSees(c) || (inTenant(c) && !c.accountId)) && inSegment(rule, c),
        );
        const count = (channel: Channel) => {
          const agreed = matched.filter((c) => c.consent?.[channel] === "SUBSCRIBED");
          const unsubscribed = matched.filter(
            (c) => c.consent?.[channel] === "UNSUBSCRIBED",
          ).length;
          const receiving = agreed.filter((c) =>
            channel === "EMAIL" ? c.email : isMobile(c.phone),
          ).length;
          return {
            receiving,
            unsubscribed,
            unreachable: agreed.length - receiving,
            noConsent: matched.length - agreed.length - unsubscribed,
          };
        };
        return { matched: matched.length, EMAIL: count("EMAIL"), SMS: count("SMS") };
      },
      activities: db.activities
        .filter(related)
        .sort((a, b) => b.occurredAt.localeCompare(a.occurredAt)),
      tasks: db.tasks
        .filter(related)
        .sort((a, b) => (a.dueAt ?? "9").localeCompare(b.dueAt ?? "9")),
      meetings: db.meetings
        .filter(related)
        .sort((a, b) => a.startsAt.localeCompare(b.startsAt)),
      invoices: db.invoices.filter(related).sort(byNewest),
      files: db.files.filter(related).sort(byNewest),
      quotes: db.quotes.filter(related).sort(byNewest),
      checklists: db.checklists.filter(related),
      reviews: db.reviews.filter(related),
      templates: db.templates.filter(inTenant),
      autoReview: db.autoReview.includes(session.tenantId),
      hasCalendar: db.calendarUserIds.includes(me.userId),
      notifications: db.notifications
        .filter((n) => inTenant(n) && n.userId === me.userId)
        .sort(byNewest),
      /** A customer with this email, also when the contact is out of scope. */
      emailOwner: (email: string | undefined) =>
        email
          ? db.contacts.find(
              (c) => inTenant(c) && c.accountId && c.email?.toLowerCase() === email.toLowerCase(),
            )
          : undefined,
      /** Names of related records may be shown even when the record itself cannot be opened. */
      accountName: (id?: string) => {
        const account = accounts.find((a) => a.id === id);
        return [account?.name, contactByAccount.get(id)?.companyName].filter(Boolean).join(", ");
      },
      /** Of a lead, contact or anything about a customer. */
      companyOf: (x: { accountId?: string; contactId?: string; companyName?: string }) =>
        (x.accountId ? contactByAccount.get(x.accountId) : contactById.get(x.contactId ?? ""))
          ?.companyName ?? x.companyName,
    };
  }, [db, session.tenantId, me]);

  const newRow = (owner: { ownerId: string; teamId?: string }) => ({
    id: newId(),
    tenantId: session.tenantId,
    createdAt: nowIso(),
    ownerId: owner.ownerId,
    teamId: owner.teamId,
  });
  const mine = { ownerId: me.userId, teamId: me.teamId };

  /** The account of a contact. Somebody who only asked something so far becomes a customer. */
  const openAccount = (
    d: Db,
    contact: Contact,
    owner: { ownerId: string; teamId?: string },
  ): Account => {
    if (contact.accountId) return find(d.accounts, contact.accountId);
    const account: Account = {
      ...newRow(owner),
      name: contact.name,
      status: view.lifecycle.newId,
    };
    d.accounts.push(account);
    Object.assign(contact, {
      accountId: account.id,
      ownerId: account.ownerId,
      teamId: account.teamId,
    });
    // What was saved about the contact goes along.
    for (const x of [...d.activities, ...d.tasks, ...d.meetings])
      if (x.contactId === contact.id) x.accountId ??= account.id;
    return account;
  };

  /** The contact and account of whoever a lead is about. Somebody we know is not added twice. */
  const customerOf = (
    d: Db,
    lead: Omit<NewLeadValues, "ownerId">,
    owner: { ownerId: string; teamId?: string },
  ) => {
    let contact = d.contacts.find((c) =>
      lead.contactId
        ? c.id === lead.contactId
        : c.tenantId === session.tenantId && !c.deletedAt && isSamePerson(c, lead),
    );
    if (contact) {
      contact.companyName ??= lead.companyName;
      // New data from a third party needs a new notice.
      if (noticeOf(lead.source) === "PENDING")
        Object.assign(contact, { privacyNotice: "PENDING", privacyNotifiedAt: undefined });
    } else {
      const { name, companyName, title, phone, email, source, sourceDetail } = lead;
      contact = {
        ...newRow(owner),
        name,
        companyName,
        title,
        phone,
        email,
        source,
        sourceDetail,
        privacyNotice: noticeOf(source),
      };
      d.contacts.push(contact);
    }
    return { accountId: openAccount(d, contact, owner).id, contactId: contact.id };
  };

  const setStage = (d: Db, o: Lead, to: Stage, reason?: string, isCorrection = false) => {
    d.stageChanges.push({
      id: newId(),
      tenantId: o.tenantId,
      createdAt: nowIso(),
      leadId: o.id,
      from: o.stage,
      to,
      amount: o.amount,
      reason,
      isCorrection,
      byId: me.userId,
    });
    o.stage = to;
    o.closedAt = isClosedStage(to) ? nowIso() : undefined;
    o.closedReason = isClosedStage(to) ? reason : undefined;
  };

  const notify = (
    d: Db,
    userId: string,
    type: Db["notifications"][number]["type"],
    subject: string,
    path: string,
  ) =>
    d.notifications.push({
      id: newId(),
      tenantId: session.tenantId,
      createdAt: nowIso(),
      userId,
      type,
      subject,
      path,
    });
  const log = (d: Db, links: Links, type: Activity["type"], content: string) => {
    const { leadId, projectId, accountId, contactId } = links;
    d.activities.push({
      ...newRow(mine),
      leadId,
      projectId,
      accountId,
      contactId,
      type,
      content,
      occurredAt: nowIso(),
    });
  };
  const requestReview = (d: Db, projectId: string) => {
    if (d.reviews.some((r) => r.projectId === projectId && !r.deletedAt)) return;
    const { accountId } = find(d.projects, projectId);
    d.reviews.push({ ...newRow(mine), projectId, accountId });
    log(d, { projectId, accountId }, "EMAIL", "Asked the customer for a review");
  };

  return {
    ...view,
    me,
    tenant: { ...find(TENANTS, session.tenantId), ...db.profiles[session.tenantId]! },
    tenants: TENANTS.map((x) => ({ ...x, name: db.profiles[x.id]!.name })).filter((t) =>
      db.memberships.some(
        (m) => isActive(m) && m.tenantId === t.id && m.userId === session.userId,
      ),
    ),
    pageState,
    setPageState,

    viewAs: (userId: string) => {
      const own = db.memberships.filter((m) => isActive(m) && m.userId === userId);
      const stays = own.some((m) => m.tenantId === session.tenantId);
      const tenantId = stays
        ? session.tenantId
        : own[0]!.tenantId;
      commit({ session: { userId, tenantId } });
    },
    switchTenant: (tenantId: string) => commit({ session: { ...session, tenantId } }),
    reset: () => {
      setPageState("normal");
      commit({ db: seed(), session: FIRST_SESSION });
    },
    readNotifications: (ids: string[]) =>
      change((d) => {
        for (const n of d.notifications) if (ids.includes(n.id)) n.readAt ??= nowIso();
      }),

    /**
     * The first lead also creates the account. An enquiry leaves the pool, and an email is saved as
     * activity, once the lead exists.
     */
    createLead: (values: NewLeadValues, from: { poolId?: string; mailId?: string }) =>
      change((d) => {
        const member = memberOf(d, values.ownerId);
        const owner = { ownerId: member.userId, teamId: member.teamId };
        const row = newRow(owner);
        const links = customerOf(d, values, owner);
        d.leads.push({
          ...values,
          ...links,
          ...row,
          stage: view.openStages[0]!.id,
          privacyNotice: noticeOf(values.source),
        });
        d.stageChanges.push({
          id: newId(),
          tenantId: row.tenantId,
          createdAt: row.createdAt,
          leadId: row.id,
          to: view.openStages[0]!.id,
          byId: me.userId,
        });
        if (from.poolId) find(d.pool, from.poolId).deletedAt = nowIso();
        if (from.mailId) {
          const mail = find(d.mails, from.mailId);
          mail.loggedAt = nowIso();
          d.activities.push({
            ...row,
            id: newId(),
            leadId: row.id,
            ...links,
            type: "EMAIL",
            content: `${mail.subject}\n${mail.body}`,
            occurredAt: mail.createdAt,
          });
        }
        if (member.userId !== me.userId) {
          d.notifications.push({
            id: newId(),
            tenantId: session.tenantId,
            createdAt: nowIso(),
            userId: member.userId,
            type: "RECORD_ASSIGNED",
            subject: values.projectName,
            path: `/leads/${row.id}`,
          });
        }
        return row.id;
      }),

    readMail: (id: string) =>
      change((d) => {
        find(d.mails, id).readAt ??= nowIso();
      }),
    /** Saves the email as an activity on a customer or lead. */
    logMail: (mail: Mail, links: Links) =>
      change((d) => {
        find(d.mails, mail.id).loggedAt = nowIso();
        d.activities.push({
          ...newRow(mine),
          ...links,
          type: "EMAIL",
          content: `${mail.subject}\n${mail.body}`,
          occurredAt: mail.createdAt,
        });
      }),
    /**
     * For work without a lead, for an account or for a contact that has none yet. It belongs to the
     * owner of the account, whoever creates it.
     */
    createProject: (
      customer: { accountId: string } | { contactId: string },
      values: Pick<Project, "name" | "startDate" | "dueDate">,
    ) =>
      change((d) => {
        const account =
          "accountId" in customer
            ? find(d.accounts, customer.accountId)
            : openAccount(d, find(d.contacts, customer.contactId), mine);
        const row = newRow(account);
        d.projects.push({
          ...row,
          ...values,
          accountId: account.id,
          status: view.projectStages[0]!.id,
        });
        return row.id;
      }),
    setProjectStatus: (id: string, status: ProjectStatus) =>
      change((d) => {
        Object.assign(find(d.projects, id), {
          status,
          completedAt: status === PROJECT_DONE ? nowIso() : undefined,
        });
        if (status === PROJECT_DONE && d.autoReview.includes(session.tenantId))
          requestReview(d, id);
      }),

    /** Adds a contact when there is no id. Returns the id. */
    saveContact: (
      id: string | undefined,
      values: Pick<Contact, "companyName" | "name" | "title" | "phone" | "email" | "source">,
    ) =>
      change((d) => {
        const { source, companyName, ...details } = values;
        if (id) {
          const contact = Object.assign(find(d.contacts, id), details, { companyName });
          // The account and its contact are the same person.
          const account = d.accounts.find((a) => a.id === contact.accountId);
          if (account) account.name = details.name;
          return id;
        }
        const row = newRow({ ownerId: "" });
        d.contacts.push({
          ...row,
          ...details,
          companyName,
          source,
          privacyNotice: noticeOf(source),
        });
        return row.id;
      }),
    setConsent: (contactId: string, channel: Channel, value: Marketing) =>
      change((d) => {
        const contact = find(d.contacts, contactId);
        contact.consent = { ...contact.consent, [channel]: value };
      }),
    createSegment: (values: Pick<Segment, "name" | "rule">) =>
      change((d) => {
        const { id, tenantId, createdAt } = newRow(mine);
        d.segments.push({ id, tenantId, createdAt, ...values });
        return id;
      }),
    saveCampaign: (
      id: string | undefined,
      values: Pick<
        Campaign,
        "name" | "channel" | "segmentId" | "subject" | "body" | "status" | "repeat" | "sendAt"
      >,
    ) =>
      change((d) => {
        if (id) Object.assign(find(d.campaigns, id), values);
        else d.campaigns.push({ ...newRow(mine), ...values });
      }),
    setCampaignStatus: (id: string, status: "SCHEDULED" | "PAUSED") =>
      change((d) => {
        const campaign = find(d.campaigns, id);
        campaign.status = status;
        // A repeating campaign that was paused past its send time goes on with the next one.
        if (status === "SCHEDULED" && campaign.sendAt && campaign.repeat !== "ONCE") {
          const unit = campaign.repeat === "WEEKLY" ? "week" : "month";
          // Always counted from the first date, so the 31st does not drift to the 28th.
          const first = dayjs(campaign.sendAt);
          let next = first;
          for (let i = 1; next.isBefore(dayjs()); i++) next = first.add(i, unit);
          campaign.sendAt = next.toISOString();
        }
      }),

    markNotified: (kind: "leads" | "contacts", id: string) =>
      change((d) => {
        // Once told, the person does not have to be told again for another lead.
        const contactId = kind === "contacts" ? id : find(d.leads, id).contactId;
        for (const x of [
          ...d.leads.filter((l) => l.id === id || l.contactId === contactId),
          ...d.contacts.filter((c) => c.id === contactId),
        ])
          if (x.privacyNotice === "PENDING")
            Object.assign(x, { privacyNotice: "NOTIFIED", privacyNotifiedAt: nowIso() });
      }),

    /** Creates the customer when it is new, and the project. Returns the id of the project. */
    winLead: (leadId: string, input: WinInput) =>
      change((d) => {
        const lead = find(d.leads, leadId);
        // Only a lead whose account was deleted has none.
        const { accountId, contactId } = lead.accountId ? lead : customerOf(d, lead, lead);
        const account = find(d.accounts, accountId!);
        account.status = view.lifecycle.wonId;

        // The project stays with the person who won the lead, also when a colleague owns the account.
        const project: Project = {
          ...newRow(lead),
          ...input.project,
          accountId: account.id,
          leadId,
          amount: input.amount,
          enquiryType: lead.enquiryType,
          siteAddress: lead.siteAddress,
          description: lead.remark,
          status: view.projectStages[0]!.id,
        };
        d.projects.push(project);

        for (const row of [
          ...d.activities,
          ...d.tasks,
          ...d.meetings,
          ...d.invoices,
          ...d.files,
          ...d.quotes,
        ]) {
          if (row.leadId === leadId) {
            Object.assign(row, { accountId: account.id, contactId, projectId: project.id });
          }
        }
        lead.amount = input.amount;
        setStage(d, lead, "WON");
        Object.assign(lead, { accountId: account.id, contactId, projectId: project.id });
        return project.id;
      }),

    saveLifecycle: (values: Partial<Lifecycles>) =>
      change((d) => {
        Object.assign(d.lifecycles[session.tenantId]!, values);
      }),
    setAccountStatus: (id: string, status: string) =>
      change((d) => {
        find(d.accounts, id).status = status;
      }),
    /** Returns false when open leads or unfinished projects block it, including those of colleagues. */
    deleteAccount: (id: string): boolean => {
      const { leads, projects } = latest.current.db;
      const open =
        leads.some((l) => l.accountId === id && !l.deletedAt && !isClosedStage(l.stage)) ||
        projects.some((x) => x.accountId === id && !x.deletedAt && x.status !== PROJECT_DONE);
      if (open) return false;
      change((d) => {
        const deletedAt = nowIso();
        const account = find(d.accounts, id);
        account.deletedAt = deletedAt;
        for (const r of [...d.contacts, ...d.projects]) {
          if (r.accountId === id) r.deletedAt ??= deletedAt;
        }
        // Closed leads stay, with their history, but as leads of someone who is not a customer.
        for (const l of d.leads) {
          if (l.accountId !== id) continue;
          l.companyName = view.companyOf(l);
          l.accountId = l.contactId = l.projectId = undefined;
        }
        for (const r of [
          ...d.activities,
          ...d.tasks,
          ...d.meetings,
          ...d.invoices,
          ...d.files,
          ...d.quotes,
        ]) {
          if (r.accountId === id && !r.leadId) r.deletedAt ??= deletedAt;
        }
      });
      return true;
    },

    moveStage: (id: string, to: Stage, reason?: string, isCorrection?: boolean) =>
      change((d) => setStage(d, find(d.leads, id), to, reason, isCorrection)),
    /** The first quote also moves the lead on. */
    saveQuote: (id: string, values: Pick<Lead, "amount" | "expectedCloseDate">, to?: Stage) =>
      change((d) => {
        const lead = find(d.leads, id);
        Object.assign(lead, values);
        if (to) setStage(d, lead, to);
      }),

    addActivity: (links: Links, values: Pick<Activity, "type" | "content" | "occurredAt">) =>
      change((d) => {
        d.activities.push({ ...newRow(mine), ...links, ...values });
      }),
    addTask: (links: Links, values: Pick<Task, "title" | "dueAt">) =>
      change((d) => {
        d.tasks.push({ ...newRow(mine), ...links, ...values, status: "OPEN" });
      }),
    saveTask: (id: string, values: Pick<Task, "title" | "dueAt"> & Links) =>
      change((d) => {
        Object.assign(find(d.tasks, id), values);
      }),
    /** Returns the invoice number. */
    addInvoice: (links: Links, values: Pick<Invoice, "description" | "amount" | "dueDate">) =>
      change((d) => {
        const rules = d.billing[session.tenantId]!;
        const number = `${rules.invoicePrefix}${String(rules.nextInvoice++)}`;
        d.invoices.push({ ...newRow(mine), ...links, ...values, number, status: "DRAFT" });
        d.activities.push({
          ...newRow(mine),
          ...links,
          type: "NOTE",
          content: `Invoice ${number} created in Xero`,
          occurredAt: nowIso(),
        });
        return number;
      }),
    /** Pretends that time has passed in Xero: the newest unpaid invoice moves one step on. */
    refreshInvoices: (by: keyof Links, id: string) =>
      change((d) => {
        const next = d.invoices
          .filter((x) => x[by] === id && x.status !== "PAID")
          .sort(byNewest)[0];
        if (next) next.status = next.status === "DRAFT" ? "AWAITING" : "PAID";
      }),
    addFiles: (links: Links, rows: Pick<StoredFile, "name" | "size" | "image">[]) =>
      change((d) => {
        for (const row of rows) d.files.push({ ...newRow(mine), ...links, ...row });
      }),
    deleteFile: (id: string) =>
      change((d) => {
        find(d.files, id).deletedAt = nowIso();
      }),
    /** Sends a quote. The lead gets its amount and moves to the first stage that needs a quote. */
    addQuote: (
      links: Links,
      values: Pick<Quote, "title" | "customer" | "lines" | "validUntil" | "note">,
    ) =>
      change((d) => {
        const rules = d.billing[session.tenantId]!;
        const number = `${rules.quotePrefix}${String(rules.nextQuote++)}`;
        d.quotes.push({ ...newRow(mine), ...links, ...values, number, status: "SENT" });
        if (links.leadId && !links.projectId) {
          const lead = find(d.leads, links.leadId);
          lead.amount = quoteTotal(values);
          const stages = view.openStages.map((x) => x.id);
          const quoted = view.openStages.find((x) => x.needsQuote)?.id;
          if (quoted && stages.indexOf(lead.stage) < stages.indexOf(quoted))
            setStage(d, lead, quoted);
        }
        log(d, links, "EMAIL", `Quote ${number} sent to the customer`);
        return number;
      }),
    answerQuote: (id: string, status: "ACCEPTED" | "DECLINED") =>
      change((d) => {
        const quote = find(d.quotes, id);
        quote.status = status;
        const answer = status === "ACCEPTED" ? "accepted" : "declined";
        log(d, quote, "NOTE", `The customer ${answer} quote ${quote.number} online`);
        if (status === "ACCEPTED")
          notify(d, quote.ownerId, "QUOTE_ACCEPTED", quote.title, `/customer/quote/${id}`);
      }),
    /** Adds a template when there is no id. */
    saveTemplate: (
      id: string | undefined,
      values: Pick<MessageTemplate, "kind" | "name" | "subject" | "body">,
    ) =>
      change((d) => {
        if (id) Object.assign(find(d.templates, id), values);
        else
          d.templates.push({
            id: newId(),
            tenantId: session.tenantId,
            createdAt: nowIso(),
            ...values,
          });
      }),
    deleteTemplate: (id: string) =>
      change((d) => {
        find(d.templates, id).deletedAt = nowIso();
      }),
    setAutoReview: (on: boolean) =>
      change((d) => {
        d.autoReview = d.autoReview.filter((id) => id !== session.tenantId);
        if (on) d.autoReview.push(session.tenantId);
      }),
    askReview: (projectId: string) => change((d) => requestReview(d, projectId)),
    answerReview: (id: string, rating: number, comment: string) =>
      change((d) => {
        Object.assign(find(d.reviews, id), { rating, comment });
      }),
    saveChecklist: (projectId: string, items: ChecklistItem[]) =>
      change((d) => {
        const saved = d.checklists.find((x) => x.projectId === projectId);
        if (saved) saved.items = items;
        else d.checklists.push({ ...newRow(mine), projectId, items });
      }),
    signChecklist: (projectId: string, signedBy: string, signature: string) =>
      change((d) => {
        const list = d.checklists.find((x) => x.projectId === projectId);
        if (list) Object.assign(list, { signedBy, signature, signedAt: nowIso() });
        const { accountId } = find(d.projects, projectId);
        log(d, { projectId, accountId }, "NOTE", `Checklist signed by ${signedBy}`);
      }),
    /** A note tells the colleagues who are mentioned in it. */
    addNote: (links: Links, content: string, userIds: string[], title: string, path: string) =>
      change((d) => {
        log(d, links, "NOTE", content);
        for (const userId of userIds) notify(d, userId, "MENTION", title, path);
      }),
    /** The open tasks and meetings of the old owner go to the new one as well. */
    handOver: (
      kind: "leads" | "projects" | "accounts",
      id: string,
      userId: string,
      note: string,
      /** For an account: its open leads and projects go along too. */
      withWork: boolean,
    ) =>
      change((d) => {
        const row = find<Lead | Project | Account>(d[kind], id);
        const oldOwner = row.ownerId;
        const { teamId } = memberOf(d, userId);
        const ofAccount = (x: { accountId?: string }) => kind === "accounts" && x.accountId === id;
        const work =
          kind === "accounts" && withWork
            ? [
                ...d.leads.filter((l) => ofAccount(l) && !isClosedStage(l.stage)),
                ...d.projects.filter((p) => ofAccount(p) && p.status !== PROJECT_DONE),
              ].filter((x) => x.ownerId === oldOwner)
            : [];
        const moved = new Set([id, ...work.map((x) => x.id)]);
        const follows = (x: Links) =>
          x.leadId || x.projectId
            ? moved.has(x.leadId ?? "") || moved.has(x.projectId ?? "")
            : ofAccount(x);
        const open = [
          ...d.tasks.filter((k) => k.status === "OPEN" && follows(k)),
          ...d.meetings.filter((m) => !m.isDone && follows(m)),
          ...d.contacts.filter(ofAccount),
        ].filter((x) => x.ownerId === oldOwner);
        for (const x of [row, ...work, ...open]) Object.assign(x, { ownerId: userId, teamId });
        const links: Links =
          "accountId" in row
            ? { [kind === "leads" ? "leadId" : "projectId"]: id, accountId: row.accountId }
            : kind === "accounts"
              ? { accountId: id }
              : { leadId: id };
        log(
          d,
          links,
          "NOTE",
          [`Handed over from ${userName(oldOwner)} to ${userName(userId)}`, note]
            .filter(Boolean)
            .join("\n"),
        );
        const title = "projectName" in row ? row.projectName : row.name;
        notify(d, userId, "RECORD_ASSIGNED", title, `/${kind}/${id}`);
      }),
    /** Somebody who already works for another business keeps the same user. */
    inviteMember: (values: { name: string; email: string; role: Role; teamId?: string }) =>
      change((d) => {
        const email = values.email.trim().toLowerCase();
        let user = d.users.find((u) => u.email === email);
        if (!user) {
          user = { id: newId(), name: values.name.trim(), email };
          d.users.push(user);
        }
        d.memberships.push({
          tenantId: session.tenantId,
          userId: user.id,
          role: values.role,
          teamId: values.teamId,
          status: "INVITED",
          invitedAt: nowIso(),
        });
      }),
    resendInvite: (userId: string) =>
      change((d) => {
        memberOf(d, userId).invitedAt = nowIso();
      }),
    cancelInvite: (userId: string) =>
      change((d) => {
        d.memberships = d.memberships.filter(
          (m) => m.userId !== userId || m.tenantId !== session.tenantId,
        );
      }),
    /** Also brings back a deactivated member. Their records move to the new team with them. */
    updateMember: (userId: string, values: { role: Role; teamId?: string }) =>
      change((d) => {
        const member = memberOf(d, userId);
        if (member.status === "DEACTIVATED") member.status = "ACTIVE";
        Object.assign(member, values);
        const rows: Owned[] = [
          ...d.leads,
          ...d.projects,
          ...d.accounts,
          ...d.contacts,
          ...d.campaigns,
          ...d.activities,
          ...d.tasks,
          ...d.meetings,
          ...d.invoices,
          ...d.files,
          ...d.quotes,
          ...d.checklists,
          ...d.reviews,
        ];
        for (const x of rows)
          if (x.tenantId === session.tenantId && x.ownerId === userId) x.teamId = values.teamId;
      }),
    /** The new owner gets all records, open tasks and planned meetings. What was done stays. */
    deactivateMember: (userId: string, newOwnerId?: string) =>
      change((d) => {
        memberOf(d, userId).status = "DEACTIVATED";
        if (!newOwnerId) return;
        const { teamId } = memberOf(d, newOwnerId);
        const rows: Owned[] = [
          ...d.leads,
          ...d.projects,
          ...d.accounts,
          ...d.contacts,
          ...d.campaigns,
          ...d.tasks.filter((k) => k.status === "OPEN"),
          ...d.meetings.filter((m) => !m.isDone),
        ];
        for (const x of rows)
          if (x.tenantId === session.tenantId && x.ownerId === userId)
            Object.assign(x, { ownerId: newOwnerId, teamId });
        notify(d, newOwnerId, "RECORD_ASSIGNED", `Work of ${userName(userId)}`, "/leads");
      }),
    saveProfile: (profile: Profile) =>
      change((d) => {
        d.profiles[session.tenantId] = profile;
      }),
    saveBilling: (values: Billing) =>
      change((d) => {
        d.billing[session.tenantId] = values;
      }),
    saveEnquiryType: (row: EnquiryTypeDef) => change((d) => saveIn(d.enquiryTypes, row)),
    deleteEnquiryType: (id: string) => change((d) => deleteIn(d.enquiryTypes, id)),
    saveService: (row: Service) => change((d) => saveIn(d.services, row)),
    deleteService: (id: string) => change((d) => deleteIn(d.services, id)),
    savePackage: (row: QuotePackage) => change((d) => saveIn(d.packages, row)),
    deletePackage: (id: string) => change((d) => deleteIn(d.packages, id)),
    /** Adds the source when it is new. */
    saveSource: (source: LeadSource) =>
      change((d) => {
        const sources = d.sources[session.tenantId]!;
        const old = sources.find((s) => s.id === source.id);
        if (old) Object.assign(old, source);
        else sources.push({ ...source, id: newId() });
      }),
    deleteSource: (id: string) =>
      change((d) => {
        d.sources[session.tenantId] = d.sources[session.tenantId]!.filter((s) => s.id !== id);
      }),
    /** Adds the role when it is new. */
    saveRole: (role: RoleRules) =>
      change((d) => {
        const roles = d.roles[session.tenantId]!;
        const old = roles.find((r) => r.id === role.id);
        if (old) Object.assign(old, role);
        else roles.push({ ...role, id: newId() });
      }),
    deleteRole: (id: string) =>
      change((d) => {
        d.roles[session.tenantId] = d.roles[session.tenantId]!.filter((r) => r.id !== id);
      }),
    /** Adds a team when there is no id. */
    saveTeam: (id: string | undefined, name: string) =>
      change((d) => {
        if (id) find(d.teams, id).name = name;
        else d.teams.push({ id: newId(), tenantId: session.tenantId, name });
      }),
    deleteTeam: (id: string) =>
      change((d) => {
        d.teams = d.teams.filter((x) => x.id !== id);
      }),
    toggleCalendar: () =>
      change((d) => {
        d.calendarUserIds = d.calendarUserIds.includes(me.userId)
          ? d.calendarUserIds.filter((id) => id !== me.userId)
          : [...d.calendarUserIds, me.userId];
      }),
    /** Adds a meeting when there is no id. A connected calendar also gives Teams meetings a link. */
    saveMeeting: (
      id: string | undefined,
      { leadId, projectId, accountId, contactId }: Links,
      values: Pick<
        Meeting,
        "type" | "title" | "startsAt" | "minutes" | "place" | "attendees" | "note"
      >,
    ) =>
      change((d) => {
        const inCalendar = d.calendarUserIds.includes(me.userId);
        const synced = {
          ...values,
          inCalendar,
          joinUrl:
            inCalendar && values.type === "TEAMS"
              ? "https://teams.microsoft.com/example"
              : undefined,
        };
        if (id) Object.assign(find(d.meetings, id), synced);
        else
          d.meetings.push({
            ...newRow(mine),
            leadId,
            projectId,
            accountId,
            contactId,
            ...synced,
          });
      }),
    cancelMeeting: (id: string) =>
      change((d) => {
        find(d.meetings, id).deletedAt = nowIso();
      }),
    finishMeeting: (id: string, result: string) =>
      change((d) => {
        const meeting = find(d.meetings, id);
        const { leadId, projectId, accountId, contactId, title, type, startsAt } = meeting;
        meeting.isDone = true;
        d.activities.push({
          ...newRow(mine),
          leadId,
          projectId,
          accountId,
          contactId,
          type: type === "SITE" ? "VISIT" : "CALL",
          content: `${title}\n${result}`,
          // The result can be added before the planned time.
          occurredAt: startsAt < nowIso() ? startsAt : nowIso(),
        });
      }),
    setTaskDone: (id: string, done: boolean) =>
      change((d) => {
        // Undo can come after the data was reset.
        const task = d.tasks.find((k) => k.id === id);
        if (task) task.status = done ? "DONE" : "OPEN";
      }),
  };
}

const StoreContext = createContext<ReturnType<typeof useStoreValue> | null>(null);

export function StoreProvider({ children }: { children: ReactNode }) {
  return <StoreContext value={useStoreValue()}>{children}</StoreContext>;
}

export function useStore() {
  const store = useContext(StoreContext);
  if (!store) throw new Error("StoreProvider is missing");
  return store;
}

export const sourceName = (id: string) => sourceDirectory.find((s) => s.id === id)?.name ?? id;
/** Data from a third party needs a privacy notice. */
export const noticeOf = (id: string): PrivacyNotice =>
  sourceDirectory.find((s) => s.id === id)?.thirdParty ? "PENDING" : "NOT_REQUIRED";
/** All sources for filters, active ones to choose from, or the ones that feed the pool. */
export const sourceOptions = (which: "all" | "entry" | "pool" = "all") =>
  sourceDirectory
    .filter((s) =>
      which === "entry" ? s.active : which === "pool" ? s.kind !== "MANUAL" : true,
    )
    .map((s) => ({ value: s.id, label: s.name }));
export const enquiryTypeName = (id: string) =>
  enquiryTypeDirectory.find((x) => x.id === id)?.name ?? id;
/** All types for filters, or the active ones to choose from. */
export const enquiryTypeOptions = (which: "all" | "entry" = "all") =>
  enquiryTypeDirectory
    .filter((x) => which === "all" || x.active)
    .map((x) => ({ value: x.id, label: x.name }));
export const userName = (id: string) => directory.find((u) => u.id === id)?.name ?? "";
