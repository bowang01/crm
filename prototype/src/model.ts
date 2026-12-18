// Shapes follow docs/database-schema.md, rules follow docs/domain-model.md.
// The real frontend gets all of this from the generated OpenAPI client; nothing here is meant to be reused.

/** The id of a role of the business. */
export type Role = string;
/** Can do everything, and cannot be changed or deleted. */
export const ADMIN: Role = "ADMIN";
export const SCOPES = ["OWN", "TEAM", "ALL"] as const;
export type Scope = (typeof SCOPES)[number];
export const HAND_OVER = ["NONE", "TEAM", "ALL"] as const;
export const SWITCHES = [
  "pool",
  "campaigns",
  "correct",
  "delete",
  "settings",
  "members",
] as const;
/** Each business decides what its roles can do. */
export interface RoleRules extends Record<(typeof SWITCHES)[number], boolean> {
  id: Role;
  name: string;
  scope: Scope;
  create: Scope;
  handOver: (typeof HAND_OVER)[number];
}
export const needsTeam = (role: RoleRules) =>
  [role.scope, role.create, role.handOver].includes("TEAM");
/** The id of one of the stages that the tenant has set up. */
export type AccountStatus = string;
/** How someone came back: after finished work, or after giving up before buying anything. */
export type Comeback = "RETURNED" | "RESURRECTED";
/**
 * The id of a lead stage. Tenants set up the open stages themselves; the outcomes WON, LOST and
 * DISQUALIFIED always exist, because winning, win rates and the comeback labels depend on them.
 */
export type Stage = string;
/** The id of a lead source of the business. */
export type Source = string;
/** Website forms and platforms deliver enquiries to the pool; the rest is chosen by hand. */
export const SOURCE_KINDS = ["MANUAL", "WEBSITE", "PLATFORM"] as const;
export interface LeadSource {
  id: Source;
  name: string;
  kind: (typeof SOURCE_KINDS)[number];
  /** Collected by someone else, so the person must be told (IPP3A). */
  thirdParty: boolean;
  /** A hidden source stays on old records but cannot be chosen any more. */
  active: boolean;
}
/** The id of an enquiry type of the business. */
export type EnquiryType = string;
export interface EnquiryTypeDef {
  id: EnquiryType;
  name: string;
  active: boolean;
}
/** A line of the price list, without GST. */
export interface Service {
  id: string;
  name: string;
  unit?: string;
  price: number;
  active: boolean;
}
/** A standard quote: services from the price list with a quantity. */
export interface QuotePackage {
  id: string;
  name: string;
  lines: { serviceId: string; quantity: number }[];
}
/** Who the business is, as shown on quotes, invoices and pages for customers. */
export interface Profile {
  name: string;
  legalName?: string;
  nzbn?: string;
  gstRegistered: boolean;
  gstNumber?: string;
  address?: string;
  phone?: string;
  email?: string;
  website?: string;
  bankAccount?: string;
}
export interface Billing {
  quotePrefix: string;
  nextQuote: number;
  quoteValidDays: number;
  quoteTerms: string;
  invoicePrefix: string;
  nextInvoice: number;
  paymentDays: number;
  /** Goes to Xero with each invoice. */
  invoiceNote: string;
}
/** The id of a project status. Only PROJECT_DONE always exists. */
export type ProjectStatus = string;
export type CampaignStatus = "DRAFT" | "SCHEDULED" | "PAUSED" | "SENT";
export type Repeat = "ONCE" | "WEEKLY" | "MONTHLY";
export type Marketing = "SUBSCRIBED" | "UNSUBSCRIBED";
export const CHANNELS = ["EMAIL", "SMS"] as const;
export type Channel = (typeof CHANNELS)[number];
export type PrivacyNotice = "NOT_REQUIRED" | "PENDING" | "NOTIFIED";
export type ActivityType = "CALL" | "VISIT" | "EMAIL" | "NOTE" | "SMS";

export const ENQUIRY_TYPES: EnquiryType[] = [
  "INSTALLATION",
  "MAINTENANCE",
  "INSPECTION",
  "TRAINING",
  "OTHER",
];
export const PROJECT_DONE = "COMPLETED";
export const REPEATS: Repeat[] = ["ONCE", "WEEKLY", "MONTHLY"];
export const COMEBACKS: Comeback[] = ["RETURNED", "RESURRECTED"];
export const STATUS_COLORS = ["default", "cyan", "blue", "green", "gold", "purple", "red"] as const;
export const ACTIVITY_TYPES: ActivityType[] = ["CALL", "VISIT", "EMAIL", "NOTE"];

export interface Tenant {
  id: string;
  name: string;
  timeZone: string;
}
export interface Team {
  id: string;
  tenantId: string;
  name: string;
}
export interface User {
  id: string;
  name: string;
  email: string;
}
export type MemberStatus = "ACTIVE" | "INVITED" | "DEACTIVATED";
export interface Membership {
  tenantId: string;
  userId: string;
  role: Role;
  teamId?: string;
  status: MemberStatus;
  lastActiveAt?: string;
  invitedAt?: string;
}

export interface Row {
  id: string;
  tenantId: string;
  createdAt: string;
  deletedAt?: string;
}
export interface Owned extends Row {
  ownerId: string;
  teamId?: string;
}
interface PersonSource {
  source: Source;
  sourceDetail?: string;
  privacyNotice: PrivacyNotice;
  privacyNotifiedAt?: string;
}

/** What the customer wants. Passed on from the lead to the project. */
export interface ProjectInfo {
  enquiryType?: EnquiryType;
  siteAddress?: string;
  description?: string;
  /** When the customer wants it done, YYYY-MM-DD */
  targetDate?: string;
}

/** The first version of a project, from the first contact to the won or lost quote. */
export interface Lead extends Owned, PersonSource, Omit<ProjectInfo, "description"> {
  projectName: string;
  name: string;
  companyName?: string;
  title?: string;
  phone?: string;
  email?: string;
  stage: Stage;
  remark?: string;
  /** The quote, excluding GST. A number is fine for fake data; the real backend uses BigDecimal. */
  amount?: number;
  /** YYYY-MM-DD, no time zone */
  expectedCloseDate?: string;
  closedAt?: string;
  /** Why it was lost or disqualified. */
  closedReason?: string;
  /** Set from the start for an existing customer, otherwise when the lead is won. */
  accountId?: string;
  contactId?: string;
  projectId?: string;
}
interface Address {
  addressLine1?: string;
  suburb?: string;
  city?: string;
  postcode?: string;
}
/** A person with a lead or project. */
export interface Account extends Owned, Address {
  name: string;
  status: AccountStatus;
  remark?: string;
}
/**
 * Everybody the business knows, from any source. Somebody who only asked something has no account
 * and no owner yet; the first lead or project creates the account.
 */
export interface Contact extends Owned, PersonSource {
  accountId?: string;
  /** A customer is a person; the company is only a detail. */
  companyName?: string;
  name: string;
  title?: string;
  phone?: string;
  email?: string;
  /** What they asked about first. */
  enquiryType?: EnquiryType;
  /** Per channel. Missing means never asked, so no marketing may be sent that way. */
  consent?: Partial<Record<Channel, Marketing>>;
}
export interface StageChange extends Row {
  leadId: string;
  from?: Stage;
  to: Stage;
  amount?: number;
  /** Why it was lost or disqualified. Stays here when the lead is reopened. */
  reason?: string;
  /** Made by a manager or admin to fix a mistake. */
  isCorrection?: boolean;
  byId: string;
}
export interface Links {
  leadId?: string;
  accountId?: string;
  contactId?: string;
  projectId?: string;
}
export interface Activity extends Owned, Links {
  type: ActivityType;
  content: string;
  occurredAt: string;
}
export interface Task extends Owned, Links {
  title: string;
  dueAt?: string;
  status: "OPEN" | "DONE";
}
export const MEETING_TYPES = ["SITE", "TEAMS", "PHONE"] as const;
export type MeetingType = (typeof MEETING_TYPES)[number];
export interface Meeting extends Owned, Links {
  type: MeetingType;
  title: string;
  startsAt: string;
  minutes: number;
  place?: string;
  /** Email addresses. */
  attendees: string[];
  note?: string;
  /** In the Outlook calendar of the owner. */
  inCalendar: boolean;
  joinUrl?: string;
  /** The result was added. */
  isDone?: boolean;
}
/** A draft in Xero. The amount is without GST. */
export interface Invoice extends Owned, Links {
  number: string;
  description: string;
  amount: number;
  dueDate: string;
  /** As Xero reports it; overdue follows from the due date. */
  status: "DRAFT" | "AWAITING" | "PAID";
}
export const isOverdue = (x: Invoice, today: string) =>
  x.status === "AWAITING" && x.dueDate < today;
export interface StoredFile extends Owned, Links {
  name: string;
  size: number;
  /** A small copy of a photo. */
  image?: string;
}
export interface QuoteLine {
  description: string;
  quantity: number;
  /** For one, without GST. */
  price: number;
}
export interface Quote extends Owned, Links {
  number: string;
  title: string;
  customer: string;
  lines: QuoteLine[];
  validUntil: string;
  note?: string;
  status: "SENT" | "ACCEPTED" | "DECLINED";
}
/** Without GST. */
export const quoteTotal = ({ lines }: Pick<Quote, "lines">) =>
  Math.round(lines.reduce((sum, x) => sum + x.quantity * x.price, 0) * 100) / 100;
export type TemplateKind = Channel;
export interface MessageTemplate extends Row {
  kind: TemplateKind;
  name: string;
  subject?: string;
  body: string;
  /** Offered first when somebody has to be reminded to pay. */
  isReminder?: boolean;
}
export interface ChecklistItem {
  text: string;
  isDone: boolean;
}
export interface Checklist extends Owned, Links {
  items: ChecklistItem[];
  signedBy?: string;
  signedAt?: string;
  /** Picture of the signature. */
  signature?: string;
}
/** Created when the customer is asked. */
export interface Review extends Owned, Links {
  rating?: number;
  comment?: string;
}
export interface Notification extends Row {
  userId: string;
  type: "TASK_DUE" | "RECORD_ASSIGNED" | "MENTION" | "QUOTE_ACCEPTED" | "INVOICE_OVERDUE";
  subject: string;
  path: string;
  readAt?: string;
}

/** An enquiry nobody owns yet. Everyone in the tenant sees it until someone takes it. */
export interface PoolLead extends Row, PersonSource {
  contactId?: string;
  enquiryType: EnquiryType;
  name: string;
  companyName?: string;
  phone?: string;
  email?: string;
  message: string;
}
export interface Mail extends Row {
  /** The mailbox it arrived in. */
  userId: string;
  fromName: string;
  fromEmail: string;
  subject: string;
  body: string;
  readAt?: string;
  loggedAt?: string;
}
export interface Project extends Owned, Omit<ProjectInfo, "targetDate"> {
  accountId: string;
  leadId?: string;
  /** The agreed amount, excluding GST. */
  amount?: number;
  name: string;
  status: ProjectStatus;
  /** YYYY-MM-DD */
  startDate?: string;
  dueDate?: string;
  completedAt?: string;
}
/** How long ago something was, in months: from (inclusive) to (exclusive). */
export const PERIODS = {
  M0_1: [0, 1],
  M1_3: [1, 3],
  M3_6: [3, 6],
  M6_11: [6, 11],
  M11_12: [11, 12],
  M12: [12, Infinity],
} as const;
export type Period = keyof typeof PERIODS;
export const AUDIENCES = ["CUSTOMERS", "ENQUIRIES", "EVERYONE"] as const;
export interface SegmentRule {
  who: (typeof AUDIENCES)[number];
  // Only for customers.
  accountStatus?: AccountStatus;
  comeback?: Comeback;
  /** When their last project was completed. */
  completed?: Period;
  // For everybody.
  /** When they first got in touch. */
  since?: Period;
  source?: Source;
  /** What they asked about or had done. */
  enquiryType?: EnquiryType;
  city?: string;
}
export interface Segment extends Row {
  name: string;
  rule: SegmentRule;
}
export interface Campaign extends Owned {
  name: string;
  channel: Channel;
  segmentId: string;
  /** Only for email. */
  subject?: string;
  body: string;
  status: CampaignStatus;
  repeat: Repeat;
  /** The next or only moment to send. */
  sendAt?: string;
  sentCount?: number;
}

export interface LifecycleStage {
  id: string;
  name: string;
  color: (typeof STATUS_COLORS)[number];
  /** Only for lead stages: a lead gets here by adding a quote. */
  needsQuote?: boolean;
}
export interface AccountLifecycle {
  stages: LifecycleStage[];
  /** The stage of an account that is added by hand. */
  newId: string;
  /** The stage of an account when one of its leads is won. */
  wonId: string;
  /** Which labels are shown. */
  labels: Record<Comeback, boolean>;
}
/** Set up per tenant by an admin. New leads and projects start at the first one. */
export interface Lifecycles {
  account: AccountLifecycle;
  lead: LifecycleStage[];
  project: LifecycleStage[];
}

export interface Db {
  users: User[];
  teams: Team[];
  memberships: Membership[];
  /** By tenant id. */
  roles: Record<string, RoleRules[]>;
  /** By tenant id. */
  sources: Record<string, LeadSource[]>;
  /** The settings below are by tenant id as well. */
  profiles: Record<string, Profile>;
  enquiryTypes: Record<string, EnquiryTypeDef[]>;
  services: Record<string, Service[]>;
  packages: Record<string, QuotePackage[]>;
  billing: Record<string, Billing>;
  /** By tenant id. */
  lifecycles: Record<string, Lifecycles>;
  pool: PoolLead[];
  mails: Mail[];
  projects: Project[];
  segments: Segment[];
  campaigns: Campaign[];
  leads: Lead[];
  accounts: Account[];
  contacts: Contact[];
  stageChanges: StageChange[];
  activities: Activity[];
  tasks: Task[];
  meetings: Meeting[];
  invoices: Invoice[];
  files: StoredFile[];
  quotes: Quote[];
  templates: MessageTemplate[];
  checklists: Checklist[];
  reviews: Review[];
  /** Tenants that ask for a review as soon as a project is completed. */
  autoReview: string[];
  /** Users who connected their Outlook calendar. */
  calendarUserIds: string[];
  notifications: Notification[];
}

// Rules

export const isClosedStage = (stage: Stage) =>
  stage === "WON" || stage === "LOST" || stage === "DISQUALIFIED";

/** Without a quote a lead is disqualified, with one the deal is lost. Only the second counts as a loss. */
export function closingStage(lead: Lead): "LOST" | "DISQUALIFIED" | undefined {
  if (isClosedStage(lead.stage)) return undefined;
  return lead.amount === undefined ? "DISQUALIFIED" : "LOST";
}

/** Looks at what the same customer or person asked for before this lead. */
export function comebackOf(lead: Lead, db: Db): Comeback | undefined {
  const same = (a?: string, b?: string) => Boolean(a) && a?.toLowerCase() === b?.toLowerCase();
  const earlier = db.leads.filter(
    (l) =>
      l.tenantId === lead.tenantId &&
      !l.deletedAt &&
      l.closedAt !== undefined &&
      l.closedAt < lead.createdAt &&
      (same(l.accountId, lead.accountId) || same(l.email, lead.email) || same(l.phone, lead.phone)),
  );
  const won = earlier.filter((l) => l.stage === "WON");
  if (won.length > 0) {
    const isDone = (l: Lead) =>
      db.projects.find((x) => x.id === l.projectId)?.status === PROJECT_DONE;
    return won.every(isDone) ? "RETURNED" : undefined;
  }
  return earlier.some((l) => l.stage === "LOST") ? "RESURRECTED" : undefined;
}

/** Data collected from a third party needs a privacy notice (IPP3A). */

type Reachable = Pick<Contact, "email" | "phone">;
/** The same email, or the same phone when one of the two has no email. */
export const isSamePerson = (a: Reachable, b: Reachable) =>
  a.email && b.email
    ? a.email.toLowerCase() === b.email.toLowerCase()
    : Boolean(a.phone) && a.phone?.replace(/\D/g, "") === b.phone?.replace(/\D/g, "");

/** A text message can only go to a mobile number. In New Zealand those start with 02. */
export const isMobile = (phone?: string) =>
  /^(\+?64|0)2/.test(phone?.replace(/[\s()-]/g, "") ?? "");

/** A long text is sent, and paid for, as several. Letters such as ā leave less room in each. */
export function smsParts(text: string) {
  const isPlain = /^[\x00-\x7F£¥èéùìòÇØøÅåÄÖÑÜäöñüàßÆæÉ€§¿¡]*$/.test(text);
  const [single, each] = isPlain ? [160, 153] : [70, 67];
  return text.length <= single ? 1 : Math.ceil(text.length / each);
}
