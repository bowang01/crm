import dayjs from "dayjs";
import timezone from "dayjs/plugin/timezone";
import utc from "dayjs/plugin/utc";
import { moduleSeed } from "./moduleData";
import {
  ENQUIRY_TYPES,
  isClosedStage,
  isSamePerson,
  type Account,
  type Activity,
  type Contact,
  type Db,
  type Lead,
  type Lifecycles,
  type Membership,
  type Owned,
  type Project,
  type Row,
  type Stage,
  type Invoice,
  type Meeting,
  type MessageTemplate,
  type QuoteLine,
  type StoredFile,
  type Task,
  type Billing,
  type EnquiryTypeDef,
  type LeadSource,
  type Profile,
  type QuotePackage,
  type Service,
  type RoleRules,
  type Team,
  type Tenant,
  type User,
} from "./model";

// Every person, company, number and address below is invented. Dates are relative to today.

export const TENANTS: Tenant[] = [
  { id: "t1", name: "Harbourline Fire & Safety", timeZone: "Pacific/Auckland" },
  { id: "t2", name: "Southern Sign Works", timeZone: "Pacific/Auckland" },
];
export const TEAMS: Team[] = [
  { id: "akl", tenantId: "t1", name: "Auckland" },
  { id: "wlg", tenantId: "t1", name: "Wellington" },
  { id: "chc", tenantId: "t2", name: "Canterbury" },
];
export const USERS: User[] = [
  { id: "aroha", name: "Aroha Ngata", email: "aroha@example.co.nz" },
  { id: "tom", name: "Tom Pritchard", email: "tom@example.co.nz" },
  { id: "mei", name: "Mei Zhang", email: "mei@example.co.nz" },
  { id: "ben", name: "Ben Whitcombe", email: "ben@example.co.nz" },
  { id: "claire", name: "Claire Dunne", email: "claire@example.co.nz" },
  { id: "sam", name: "Sam Tuilagi", email: "sam@example.co.nz" },
  { id: "lena", name: "Lena Fischer", email: "lena@example.co.nz" },
];
export const MEMBERSHIPS: Omit<Membership, "status">[] = [
  { tenantId: "t1", userId: "aroha", role: "SALES_REP", teamId: "akl" },
  { tenantId: "t1", userId: "tom", role: "SALES_REP", teamId: "akl" },
  { tenantId: "t1", userId: "mei", role: "SALES_REP", teamId: "wlg" },
  { tenantId: "t1", userId: "ben", role: "MANAGER", teamId: "akl" },
  { tenantId: "t1", userId: "claire", role: "ADMIN" },
  { tenantId: "t2", userId: "aroha", role: "MANAGER", teamId: "chc" },
  { tenantId: "t2", userId: "sam", role: "SALES_REP", teamId: "chc" },
  { tenantId: "t2", userId: "claire", role: "ADMIN" },
];
/** The people the prototype can be viewed as. */
export const PERSONAS = ["aroha", "ben", "claire"];

dayjs.extend(utc);
dayjs.extend(timezone);

const now = dayjs().startOf("hour");
const ago = (days: number, hours = 0) =>
  now.subtract(days, "day").subtract(hours, "hour").toISOString();
const ahead = (days: number) => now.add(days, "day").toISOString();
const day = (offset: number) => now.add(offset, "day").format("YYYY-MM-DD");

/** Still to come today in New Zealand, whatever the time is. */
const laterToday = () => {
  const local = dayjs().tz("Pacific/Auckland");
  const five = local.startOf("day").hour(17);
  return (five.isAfter(local) ? five : local.endOf("day")).toISOString();
};
/** A few days ago, but always in the current month in New Zealand. */
const thisMonth = () => ago(Math.min(4, dayjs().tz("Pacific/Auckland").date() - 1));

const teamOf = (tenantId: string, userId: string) =>
  MEMBERSHIPS.find((m) => m.tenantId === tenantId && m.userId === userId)?.teamId;
const owned = (id: string, ownerId: string, days: number, tenantId = "t1") => ({
  id,
  tenantId,
  ownerId,
  teamId: teamOf(tenantId, ownerId),
  createdAt: ago(days),
});

/** Nobody follows up yet. */
const unowned = ({ id, tenantId, createdAt }: Row): Owned => ({
  id,
  tenantId,
  createdAt,
  ownerId: "",
});

/** The seed names the company and its details on the account; only the name moves to the person. */
type SeedAccount = Account & {
  companyName?: string;
  nzbn?: string;
  industry?: string;
  website?: string;
};
const accounts: SeedAccount[] = [
  {
    ...owned("a1", "aroha", 210),
    name: "Priya Raman",
    companyName: "Kauri Lane Hospitality Ltd",
    nzbn: "9429000000017",
    industry: "Hospitality",
    status: "ACTIVE",
    website: "kaurilane.example",
    addressLine1: "18 Kauri Lane",
    suburb: "Grey Lynn",
    city: "Auckland",
    postcode: "1021",
    remark: "Four cafes. Prefers site visits before 10 am, when the kitchens are quiet.",
  },
  {
    ...owned("a2", "aroha", 95),
    name: "Wiremu Parata",
    companyName:
      "Te Awa Marine & Coastal Engineering Contractors (North Island) Limited Partnership",
    nzbn: "9429000000024",
    industry: "Construction",
    status: "ACTIVE",
    website: "teawamarine.example",
    addressLine1: "Unit 4, 260 Wharf Road",
    suburb: "Onehunga",
    city: "Auckland",
    postcode: "1061",
  },
  {
    ...owned("a3", "aroha", 40),
    name: "Margaret O'Sullivan",
    status: "PAST",
    addressLine1: "7 Rata Street",
    suburb: "Titirangi",
    city: "Auckland",
    postcode: "0604",
  },
  {
    ...owned("a5", "tom", 160),
    name: "Grant Hollis",
    companyName: "Manukau Cold Stores Ltd",
    nzbn: "9429000000055",
    industry: "Logistics",
    status: "ACTIVE",
    addressLine1: "92 Depot Drive",
    suburb: "Wiri",
    city: "Auckland",
    postcode: "2104",
  },
  {
    ...owned("a6", "mei", 130),
    name: "Helena Costa",
    companyName: "Cuba Quarter Apartments",
    industry: "Property",
    status: "ACTIVE",
    addressLine1: "210 Cuba Street",
    suburb: "Te Aro",
    city: "Wellington",
    postcode: "6011",
  },
  {
    ...owned("b1", "sam", 70, "t2"),
    name: "Ollie Barnes",
    companyName: "Avon Cycles Ltd",
    industry: "Retail",
    status: "ACTIVE",
    addressLine1: "33 Riverside Mews",
    suburb: "Riccarton",
    city: "Christchurch",
    postcode: "8011",
  },
];

const contacts: Contact[] = [
  {
    ...owned("c1", "aroha", 210),
    accountId: "a1",
    name: "Priya Raman",
    title: "Operations Manager",
    phone: "021 555 0131",
    email: "priya@kaurilane.example",
    source: "WEBSITE",
    privacyNotice: "NOT_REQUIRED",
  },
  {
    ...unowned(owned("c2", "aroha", 60)),
    companyName: "Kauri Lane Hospitality Ltd",
    name: "Daniel Foster",
    title: "Accounts Payable",
    email: "accounts@kaurilane.example",
    source: "REFERRAL",
    sourceDetail: "Priya Raman",
    privacyNotice: "PENDING",
  },
  {
    ...owned("c3", "aroha", 95),
    accountId: "a2",
    name: "Wiremu Parata",
    title: "Health and Safety Lead",
    phone: "027 555 0166",
    email: "wiremu@teawamarine.example",
    source: "EVENT",
    sourceDetail: "Safety expo",
    privacyNotice: "NOT_REQUIRED",
  },
  {
    ...owned("c4", "aroha", 40),
    accountId: "a3",
    name: "Margaret O'Sullivan",
    phone: "022 555 0184",
    email: "margaret@osullivan.example",
    source: "PHONE",
    privacyNotice: "NOT_REQUIRED",
  },
  {
    ...owned("c5", "tom", 160),
    accountId: "a5",
    name: "Grant Hollis",
    title: "Site Manager",
    phone: "021 555 0112",
    email: "grant@manukaucold.example",
    source: "PURCHASED_LIST",
    sourceDetail: "Logistics directory",
    privacyNotice: "NOTIFIED",
    privacyNotifiedAt: ago(150),
  },
  {
    ...owned("c6", "mei", 130),
    accountId: "a6",
    name: "Helena Costa",
    title: "Body Corporate Chair",
    phone: "04 555 0164",
    email: "helena@cubaquarter.example",
    source: "WEBSITE",
    privacyNotice: "NOT_REQUIRED",
  },
  {
    ...owned("d1", "sam", 70, "t2"),
    accountId: "b1",
    name: "Ollie Barnes",
    title: "Owner",
    phone: "021 555 0109",
    email: "ollie@avoncycles.example",
    source: "PHONE",
    privacyNotice: "NOT_REQUIRED",
  },
];

const leads: Lead[] = [
  {
    ...owned("l1", "aroha", 2),
    projectName: "Alarm testing, two childcare centres",
    enquiryType: "INSPECTION",
    siteAddress: "12 Westgate Drive, Massey, Auckland 0614",
    targetDate: day(40),
    name: "Josh Taupo",
    companyName: "Westgate Childcare Trust",
    title: "Centre Manager",
    phone: "021 555 0150",
    email: "josh@westgatechildcare.example",
    stage: "CONTACTED",
    source: "REFERRAL",
    sourceDetail: "Priya Raman, Kauri Lane Hospitality",
    privacyNotice: "PENDING",
    remark: "Needs alarm testing at two centres before the new term. Asked for a visit next week.",
  },
  // Same email as an existing contact of this rep.
  {
    ...owned("l2", "aroha", 1),
    projectName: "Ponsonby cafe fit-out",
    enquiryType: "INSTALLATION",
    targetDate: day(60),
    name: "Priya Raman",
    companyName: "Kauri Lane Hospitality",
    title: "Operations Manager",
    phone: "021 555 0131",
    email: "priya@kaurilane.example",
    stage: "NEW",
    source: "WEBSITE",
    privacyNotice: "NOT_REQUIRED",
    remark: "Web form: opening a fifth cafe in Ponsonby and needs extinguishers and signage.",
  },
  {
    ...owned("l3", "aroha", 3),
    projectName: "Smoke alarm check, rental house",
    enquiryType: "INSPECTION",
    name: "Anita Verma",
    phone: "022 555 0175",
    email: "anita@verma.example",
    stage: "NEW",
    source: "PHONE",
    privacyNotice: "NOT_REQUIRED",
    remark: "Homeowner. Wants smoke alarms checked before the house is rented out.",
  },
  // Same email as a contact that belongs to a colleague, which this rep cannot open.
  {
    ...owned("l4", "aroha", 5),
    projectName: "Truck depot extinguishers",
    enquiryType: "MAINTENANCE",
    name: "Grant Hollis",
    companyName: "Hollis Transport",
    phone: "021 555 0112",
    email: "grant@manukaucold.example",
    stage: "CONTACTED",
    source: "EVENT",
    sourceDetail: "Safety expo",
    privacyNotice: "NOT_REQUIRED",
  },
  {
    ...owned("l5", "aroha", 12),
    projectName: "Workshop extinguisher service",
    enquiryType: "MAINTENANCE",
    name: "Peter Lund",
    companyName: "Lund Joinery",
    email: "peter@lundjoinery.example",
    stage: "DISQUALIFIED",
    closedAt: ago(10),
    closedReason: "Already has a three-year contract with another provider.",
    source: "PURCHASED_LIST",
    sourceDetail: "Trades directory",
    privacyNotice: "PENDING",
  },
  {
    ...owned("l6", "aroha", 41),
    projectName: "Home smoke alarms",
    enquiryType: "INSTALLATION",
    name: "Margaret O'Sullivan",
    phone: "022 555 0184",
    email: "margaret@osullivan.example",
    stage: "WON",
    source: "PHONE",
    privacyNotice: "NOT_REQUIRED",
    remark: "Six smoke alarms, supplied and fitted.",
    siteAddress: "7 Rata Street, Titirangi, Auckland 0604",
    amount: 780,
    expectedCloseDate: day(-30),
    closedAt: ago(28),
    accountId: "a3",
    contactId: "c4",
    projectId: "j3",
  },
  {
    ...owned("l7", "tom", 4),
    projectName: "Print room fire warden training",
    enquiryType: "TRAINING",
    name: "Sela Fifita",
    companyName: "Otahuhu Print House",
    phone: "09 555 0171",
    stage: "NEW",
    source: "WEBSITE",
    privacyNotice: "NOT_REQUIRED",
  },
  {
    ...owned("l8", "mei", 6),
    projectName: "Boat shed evacuation plan",
    enquiryType: "OTHER",
    name: "Rob Keane",
    companyName: "Petone Boat Sheds",
    phone: "04 555 0129",
    stage: "NEW",
    source: "PHONE",
    privacyNotice: "NOT_REQUIRED",
  },
  {
    ...owned("m1", "sam", 2, "t2"),
    projectName: "Bakery window signs",
    enquiryType: "INSTALLATION",
    name: "Kate Moffat",
    companyName: "Lyttelton Bakehouse",
    phone: "03 555 0126",
    stage: "NEW",
    source: "WEBSITE",
    privacyNotice: "NOT_REQUIRED",
  },
];

/** A lead of an existing customer: the person comes from the contact. */
const customerLead = (
  base: ReturnType<typeof owned>,
  contactId: string,
  rest: Pick<Lead, "projectName" | "stage"> & Partial<Lead>,
): Lead => {
  const contact = contacts.find((c) => c.id === contactId)!;
  return {
    ...base,
    accountId: contact.accountId,
    contactId,
    name: contact.name,
    title: contact.title,
    phone: contact.phone,
    email: contact.email,
    source: "PHONE",
    privacyNotice: "NOT_REQUIRED",
    ...rest,
  };
};

leads.push(
  // Finished work, and now something new.
  customerLead(owned("l11", "aroha", 2), "c4", {
    projectName: "Heat alarm for the garage",
    enquiryType: "INSTALLATION",
    stage: "NEW",
  }),
  // Gave up on a quote, and now asks again.
  {
    ...owned("l9", "aroha", 150),
    projectName: "Warehouse sprinkler check",
    enquiryType: "INSPECTION",
    name: "Tanya Brooks",
    companyName: "Brooks Pallets",
    phone: "021 555 0147",
    email: "tanya@brookspallets.example",
    stage: "LOST",
    amount: 4100,
    closedAt: ago(120),
    closedReason: "Put the move to the new warehouse on hold.",
    source: "WEBSITE",
    privacyNotice: "NOT_REQUIRED",
  },
  {
    ...owned("l10", "aroha", 3),
    projectName: "New warehouse, sprinklers and extinguishers",
    enquiryType: "INSTALLATION",
    name: "Tanya Brooks",
    companyName: "Brooks Pallets",
    phone: "021 555 0147",
    email: "tanya@brookspallets.example",
    stage: "CONTACTED",
    source: "PHONE",
    privacyNotice: "NOT_REQUIRED",
    remark: "The move goes ahead after all.",
  },
  customerLead(owned("o1", "aroha", 30), "c1", {
    projectName: "Annual extinguisher service, 4 sites",
    enquiryType: "MAINTENANCE",
    stage: "QUOTED",
    amount: 8640,
    expectedCloseDate: day(18),
  }),
  customerLead(owned("o2", "aroha", 80), "c3", {
    projectName: "Wharf fire system upgrade",
    enquiryType: "INSTALLATION",
    siteAddress: "Berth 3, Onehunga Wharf, Auckland 1061",
    stage: "NEGOTIATION",
    amount: 148500,
    expectedCloseDate: day(-3),
  }),
  customerLead(owned("o3", "aroha", 190), "c1", {
    projectName: "Emergency lighting, Grey Lynn",
    enquiryType: "INSTALLATION",
    siteAddress: "18 Kauri Lane, Grey Lynn, Auckland 1021",
    remark: "Emergency lights for the kitchen and both exits.",
    stage: "WON",
    amount: 12350.5,
    expectedCloseDate: day(-140),
    closedAt: ago(138),
    projectId: "j1",
  }),
  customerLead(owned("o5", "aroha", 120), "c1", {
    projectName: "Staff fire warden training",
    enquiryType: "TRAINING",
    stage: "LOST",
    amount: 2400,
    closedAt: ago(75),
    closedReason: "Chose an online course instead.",
  }),
  // The account belongs to a colleague: the rep sees the lead but cannot open the account.
  customerLead(owned("o6", "aroha", 22), "c5", {
    projectName: "Freezer hall sprinkler inspection",
    enquiryType: "INSPECTION",
    stage: "CONTACTED",
  }),
  customerLead(owned("o7", "tom", 50), "c5", {
    projectName: "Depot alarm monitoring",
    enquiryType: "MAINTENANCE",
    stage: "QUOTED",
    amount: 33600,
    expectedCloseDate: day(25),
  }),
  customerLead(owned("o8", "mei", 35), "c6", {
    projectName: "Building warrant of fitness package",
    enquiryType: "INSPECTION",
    stage: "NEGOTIATION",
    amount: 26800,
    expectedCloseDate: day(9),
  }),
  customerLead(owned("o9", "aroha", 45), "c3", {
    projectName: "Extinguishers for two workboats",
    enquiryType: "INSTALLATION",
    stage: "WON",
    amount: 5900,
    closedAt: thisMonth(),
    projectId: "j4",
  }),
  customerLead(owned("o10", "tom", 40), "c5", {
    projectName: "Loading dock signage",
    enquiryType: "INSTALLATION",
    stage: "WON",
    amount: 3250,
    closedAt: thisMonth(),
    projectId: "j5",
  }),
  customerLead(owned("p1", "sam", 20, "t2"), "d1", {
    projectName: "Shopfront sign replacement",
    enquiryType: "INSTALLATION",
    stage: "QUOTED",
    amount: 5400,
    expectedCloseDate: day(14),
  }),
);

const activities: Activity[] = [
  {
    ...owned("v1", "aroha", 1),
    type: "CALL",
    content:
      "Josh called after Priya's referral. Two centres, about 60 alarms in total. Wants a site visit next week.",
    occurredAt: ago(1, 3),
    leadId: "l1",
  },
  {
    ...owned("v2", "aroha", 6),
    type: "VISIT",
    content:
      "Walked through the Grey Lynn kitchen with Priya. Two extinguishers are past their service date.",
    occurredAt: ago(6),
    accountId: "a1",
    contactId: "c1",
    leadId: "o1",
  },
  {
    ...owned("v3", "aroha", 4),
    type: "EMAIL",
    content: "Sent the proposal for all four sites. Priya will take it to the owners on Friday.",
    occurredAt: ago(4),
    accountId: "a1",
    contactId: "c1",
    leadId: "o1",
  },
  // Written by the manager on the rep's account: hidden from the rep under the current scope rules.
  {
    ...owned("v4", "ben", 3),
    type: "NOTE",
    content: "Agreed to hold last year's price if they sign for two years.",
    occurredAt: ago(3),
    accountId: "a1",
    leadId: "o1",
  },
  {
    ...owned("v5", "aroha", 9),
    type: "CALL",
    content:
      "Wiremu wants the pump replaced in the first stage, not the second. Updated scope to follow.",
    occurredAt: ago(9),
    accountId: "a2",
    contactId: "c3",
    leadId: "o2",
  },
  {
    ...owned("v6", "tom", 7),
    type: "VISIT",
    content: "Checked the panel location with Grant.",
    occurredAt: ago(7),
    accountId: "a5",
    contactId: "c5",
    leadId: "o7",
  },
];

const QUOTE_TEMPLATES: { name: string; lines: QuoteLine[] }[] = [
  {
    name: "Yearly extinguisher service",
    lines: [
      { description: "Inspect and tag an extinguisher", quantity: 20, price: 18.5 },
      { description: "Travel to the site", quantity: 1, price: 95 },
      { description: "Service report", quantity: 1, price: 120 },
    ],
  },
  {
    name: "Smoke alarm installation",
    lines: [
      { description: "Smoke alarm, 10 year battery", quantity: 6, price: 49 },
      { description: "Installation per alarm", quantity: 6, price: 35 },
    ],
  },
  {
    name: "Emergency lighting",
    lines: [
      { description: "Site survey and design", quantity: 1, price: 650 },
      { description: "LED exit light", quantity: 8, price: 185 },
      { description: "Electrician, per hour", quantity: 16, price: 110 },
    ],
  },
];

const templates: Pick<MessageTemplate, "kind" | "name" | "subject" | "body" | "isReminder">[] = [
  {
    kind: "EMAIL",
    name: "Confirm a visit",
    subject: "Our visit for {project}",
    body: "Hi {name},\n\nThis confirms our visit for {project}. Please let us know if the time no longer suits.\n\nKind regards\n{me}\n{business}",
  },
  {
    kind: "EMAIL",
    name: "Follow up a quote",
    subject: "Our quote for {project}",
    body: "Hi {name},\n\nHave you had a chance to look at our quote of {amount} for {project}? I am happy to answer any questions.\n\nKind regards\n{me}\n{business}",
  },
  {
    kind: "EMAIL",
    name: "Payment reminder",
    subject: "Reminder: invoice for {project}",
    body: "Hi {name},\n\nOur invoice of {amount} for {project} is past its due date. Could you please arrange payment this week?\n\nKind regards\n{me}\n{business}",
    isReminder: true,
  },
  {
    kind: "SMS",
    name: "On our way",
    body: "Hi {name}, we are on our way to you for {project}. {me}, {business}",
  },
  {
    kind: "SMS",
    name: "Please call back",
    body: "Hi {name}, I tried to reach you about {project}. Please call me back when it suits. {me}, {business}",
  },
];

const j1 = { accountId: "a1", contactId: "c1", projectId: "j1" };
const invoices: Invoice[] = [
  {
    ...owned("v1", "aroha", 60),
    ...j1,
    number: "INV-1001",
    description: "Emergency lighting, deposit",
    amount: 4000,
    dueDate: day(-40),
    status: "PAID",
  },
  {
    ...owned("v2", "aroha", 25),
    ...j1,
    number: "INV-1002",
    description: "Emergency lighting, materials",
    amount: 3200,
    dueDate: day(-5),
    status: "AWAITING",
  },
];

/** A drawing that stands in for a photo. */
const picture = (label: string, color: string) =>
  `data:image/svg+xml,${encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" width="640" height="420"><rect width="640" height="420" fill="${color}"/><rect x="250" y="110" width="140" height="240" rx="6" fill="#fff" opacity=".5"/><rect x="260" y="50" width="120" height="40" rx="5" fill="#2b8a3e"/><text x="320" y="78" font-family="sans-serif" font-size="24" fill="#fff" text-anchor="middle">EXIT</text><text x="24" y="396" font-family="sans-serif" font-size="22" fill="#333">${label}</text></svg>`,
  )}`;
const files: StoredFile[] = [
  {
    ...owned("f1", "aroha", 6),
    ...j1,
    name: "Kitchen exit.jpg",
    size: 2_300_000,
    image: picture("Kitchen exit", "#dbe4ff"),
  },
  {
    ...owned("f2", "aroha", 6),
    ...j1,
    name: "Back door.jpg",
    size: 1_900_000,
    image: picture("Back door", "#ffe8cc"),
  },
  { ...owned("f3", "aroha", 20), ...j1, name: "Signed contract.pdf", size: 410_000 },
  { ...owned("f4", "aroha", 2), leadId: "l1", name: "Floor plans.pdf", size: 1_250_000 },
];

const meetings: Meeting[] = [
  {
    ...owned("m1", "aroha", 1),
    type: "TEAMS",
    title: "Go through the proposal with Priya",
    startsAt: laterToday(),
    minutes: 30,
    attendees: ["priya@kaurilane.example"],
    inCalendar: true,
    joinUrl: "https://teams.microsoft.com/example",
    accountId: "a1",
    contactId: "c1",
    leadId: "o1",
  },
  {
    ...owned("m2", "aroha", 1),
    type: "SITE",
    title: "Site visit, both childcare centres",
    startsAt: ahead(2),
    minutes: 90,
    place: "Westgate, Auckland",
    attendees: [],
    note: "Bring the floor plans.",
    inCalendar: true,
    leadId: "l1",
  },
  {
    ...owned("m3", "aroha", 5),
    type: "SITE",
    title: "Measure up for the emergency lights",
    startsAt: ago(1),
    minutes: 60,
    place: "18 Kauri Lane, Grey Lynn, Auckland 1021",
    attendees: ["priya@kaurilane.example"],
    inCalendar: true,
    accountId: "a1",
    contactId: "c1",
    projectId: "j1",
  },
];

const moreMeetings: [string, Meeting["type"], string, number, string][] = [
  ["m4", "PHONE", "Call Grant about the truck depot", 4, "l4"],
  ["m5", "TEAMS", "Warehouse sprinklers, first design", 6, "l10"],
  ["m6", "SITE", "Wharf walk-through with Wiremu", 9, "o2"],
  ["m7", "TEAMS", "Yearly service planning", 27, "o1"],
];
meetings.push(
  ...moreMeetings.map(([id, type, title, inDays, leadId]): Meeting => ({
    ...owned(id, "aroha", 1),
    type,
    title,
    startsAt: dayjs()
      .tz("Pacific/Auckland")
      .add(inDays, "day")
      .startOf("day")
      .hour(9 + (inDays % 6))
      .toISOString(),
    minutes: 45,
    attendees: [],
    inCalendar: true,
    joinUrl: type === "TEAMS" ? "https://teams.microsoft.com/example" : undefined,
    leadId,
  })),
);

const tasks: Task[] = [
  {
    ...owned("k1", "aroha", 2),
    title: "Send Josh the list of documents for the site visit",
    dueAt: ahead(1),
    status: "OPEN",
    leadId: "l1",
  },
  {
    ...owned("k2", "aroha", 4),
    title: "Call Priya about the owners' decision",
    dueAt: ago(1),
    status: "OPEN",
    accountId: "a1",
    contactId: "c1",
    leadId: "o1",
  },
  {
    ...owned("k3", "aroha", 9),
    title: "Revise the scope for stage one",
    dueAt: ahead(3),
    status: "OPEN",
    accountId: "a2",
    leadId: "o2",
  },
  {
    ...owned("k4", "aroha", 8),
    title: "Book the kitchen walkthrough",
    dueAt: ago(7),
    status: "DONE",
    accountId: "a1",
  },
  {
    ...owned("k5", "tom", 5),
    title: "Quote for monitoring",
    dueAt: ahead(2),
    status: "OPEN",
    accountId: "a5",
    leadId: "o7",
  },
];
tasks.push(
  {
    ...owned("k6", "aroha", 3),
    title: "Confirm the delivery time for the emergency lights",
    dueAt: laterToday(),
    status: "OPEN",
    accountId: "a1",
    projectId: "j1",
  },
  {
    ...owned("k7", "aroha", 6),
    title: "Plan the yearly review",
    dueAt: ahead(21),
    status: "OPEN",
    accountId: "a2",
  },
  // A task does not have to be about anything.
  { ...owned("k8", "aroha", 5), title: "Update my email signature", status: "OPEN" },
  {
    ...owned("k9", "ben", 2),
    title: "Check the monitoring quote with Tom",
    dueAt: laterToday(),
    status: "OPEN",
    accountId: "a5",
    leadId: "o7",
  },
);

// Enough people to see paging, search and sorting at a realistic size.
const PLACES = [
  ["Albany", "Auckland", "0632", "09"],
  ["Henderson", "Auckland", "0612", "09"],
  ["East Tamaki", "Auckland", "2013", "09"],
  ["Petone", "Wellington", "5012", "04"],
  ["Frankton", "Hamilton", "3204", "07"],
] as const;
const FIRST = ["Rimu", "Harbour", "Tui", "Summit", "Pohutukawa", "Anchor", "Fernleaf", "Northgate"];
const SECOND = [
  ["Motors", "Automotive"],
  ["Dental", "Health"],
  ["Foods", "Food"],
  ["Property Group", "Property"],
  ["Plumbing", "Trades"],
  ["Childcare", "Education"],
  ["Timber", "Manufacturing"],
] as const;
const PEOPLE = [
  "Hemi Walker",
  "Julia Brandt",
  "Nikhil Desai",
  "Rachel Moana",
  "Owen Clarke",
  "Leilani Faleolo",
  "Simon Petrie",
  "Grace Liu",
  "Tane Rewi",
];
/** Work that was finished for the generated accounts. */
const pastProjects: Project[] = [];
for (let i = 0; i < 56; i++) {
  const [suburb, city, postcode, areaCode] = PLACES[i % PLACES.length]!;
  const [suffix, industry] = SECOND[i % SECOND.length]!;
  /** Last visit almost a year ago, so the next one is due. */
  const isYearly = i % 6 === 0;
  const account: SeedAccount = {
    ...owned(
      `g${i}`,
      city === "Wellington" ? "mei" : i % 4 ? "tom" : "aroha",
      isYearly ? 400 + i : 20 + i * 5,
    ),
    name: PEOPLE[i % PEOPLE.length]!,
    companyName: `${FIRST[i % FIRST.length]} ${suffix} Ltd`,
    industry,
    status: i % 4 ? "PAST" : "ACTIVE",
    addressLine1: `${i + 3} Example Street`,
    suburb,
    city,
    postcode,
  };
  // Every second one only asked something, so there is a contact but no account.
  const isCustomer = i % 2 === 0;
  if (isCustomer) {
    accounts.push(account);
    pastProjects.push({
      ...account,
      id: `gj${i}`,
      accountId: account.id,
      name: `Yearly service, ${suburb}`,
      status: "COMPLETED",
      dueDate: day(isYearly ? -336 - (i % 28) : -10 - i * 4),
      enquiryType: ENQUIRY_TYPES[i % ENQUIRY_TYPES.length],
    });
  }
  const person = account.name;
  const company = account.companyName ?? "";
  contacts.push({
    ...(isCustomer ? account : unowned(account)),
    id: `gc${i}`,
    accountId: isCustomer ? account.id : undefined,
    companyName: isCustomer ? undefined : company,
    name: person,
    title: "Manager",
    enquiryType: isCustomer ? undefined : ENQUIRY_TYPES[i % ENQUIRY_TYPES.length],
    phone: `${i % 5 === 4 ? areaCode : "021"} 555 02${String(i).padStart(2, "0")}`,
    email: `${person.split(" ")[0]!.toLowerCase()}@${company.replace(" Ltd", "").replaceAll(" ", "").toLowerCase()}.example`,
    source: "WEBSITE",
    privacyNotice: "NOT_REQUIRED",
    consent: {
      EMAIL: i % 5 === 1 ? "UNSUBSCRIBED" : i % 5 === 3 ? undefined : "SUBSCRIBED",
      SMS: i % 7 === 2 ? "UNSUBSCRIBED" : i % 7 === 4 || i % 7 === 5 ? undefined : "SUBSCRIBED",
    },
  });
}

// Every lead has an account and a contact. The oldest first, so a second lead finds the first one's.
for (const lead of leads.toSorted((a, b) => a.createdAt.localeCompare(b.createdAt))) {
  if (lead.accountId) continue;
  let contact = contacts.find((c) => c.tenantId === lead.tenantId && isSamePerson(c, lead));
  if (!contact?.accountId) {
    const { tenantId, ownerId, teamId, createdAt } = lead;
    const base = { tenantId, ownerId, teamId, createdAt };
    const accountId = `al-${lead.id}`;
    accounts.push({
      ...base,
      id: accountId,
      name: lead.name,
      companyName: lead.companyName,
      status: "PROSPECT",
    });
    contact = {
      ...base,
      id: `cl-${lead.id}`,
      accountId,
      name: lead.name,
      title: lead.title,
      phone: lead.phone,
      email: lead.email,
      source: lead.source,
      sourceDetail: lead.sourceDetail,
      privacyNotice: lead.privacyNotice,
    };
    contacts.push(contact);
  }
  Object.assign(lead, { accountId: contact.accountId, contactId: contact.id });
}
for (const row of [...activities, ...tasks, ...meetings, ...files]) {
  const lead = leads.find((l) => l.id === row.leadId);
  row.accountId ??= lead?.accountId;
  row.contactId ??= lead?.contactId;
}

// Everybody in the pool is a contact from the start.
const modules = moduleSeed({ owned, ago, ahead, day });
modules.projects.push(...pastProjects);
for (const entry of modules.pool) {
  let contact = contacts.find((c) => c.tenantId === entry.tenantId && isSamePerson(c, entry));
  if (!contact) {
    contact = {
      ...unowned(entry),
      id: `pc-${entry.id}`,
      name: entry.name,
      companyName: entry.companyName,
      phone: entry.phone,
      email: entry.email,
      enquiryType: entry.enquiryType,
      // The website form asks for consent.
      consent: entry.source === "WEBSITE" ? { EMAIL: "SUBSCRIBED", SMS: "SUBSCRIBED" } : undefined,
      source: entry.source,
      sourceDetail: entry.sourceDetail,
      privacyNotice: entry.privacyNotice,
    };
    contacts.push(contact);
  }
  entry.contactId = contact.id;
}

for (const contact of contacts)
  contact.companyName ??= accounts.find((a) => a.id === contact.accountId)?.companyName;
for (const account of accounts)
  for (const key of ["companyName", "nzbn", "industry", "website"] as const) delete account[key];

const STAGE_PATH = ["NEW", "CONTACTED", "QUOTED", "NEGOTIATION", "WON"];

/** Stage history that leads to the current stage, spread between creation and the last change. */
function historyOf(lead: Lead): Db["stageChanges"] {
  const path: Stage[] =
    lead.stage === "LOST"
      ? ["NEW", "CONTACTED", "QUOTED", "LOST"]
      : lead.stage === "DISQUALIFIED"
        ? ["NEW", "DISQUALIFIED"]
        : STAGE_PATH.slice(0, STAGE_PATH.indexOf(lead.stage) + 1);
  const start = dayjs(lead.createdAt);
  const end = lead.closedAt ? dayjs(lead.closedAt) : start.add(now.diff(start) * 0.7, "ms");
  return path.map((to, i) => ({
    id: `${lead.id}-h${i}`,
    tenantId: lead.tenantId,
    createdAt: (i === 0
      ? start
      : start.add((end.diff(start) * i) / (path.length - 1), "ms")
    ).toISOString(),
    leadId: lead.id,
    from: path[i - 1],
    to,
    amount: i > 1 ? lead.amount : undefined,
    reason: isClosedStage(to) ? lead.closedReason : undefined,
    byId: lead.ownerId,
  }));
}

const defaultLifecycles = (): Lifecycles => ({
  account: {
    stages: [
      { id: "PROSPECT", name: "Prospect", color: "blue" },
      { id: "ACTIVE", name: "Active", color: "green" },
      { id: "PAST", name: "Past", color: "default" },
    ],
    newId: "PROSPECT",
    wonId: "ACTIVE",
    labels: { RETURNED: true, RESURRECTED: true },
  },
  lead: [
    { id: "NEW", name: "New", color: "default" },
    { id: "CONTACTED", name: "Contacted", color: "cyan" },
    { id: "QUOTED", name: "Quoted", color: "blue", needsQuote: true },
    { id: "NEGOTIATION", name: "Negotiation", color: "gold", needsQuote: true },
    { id: "WON", name: "Won", color: "green" },
    { id: "LOST", name: "Lost", color: "red" },
    { id: "DISQUALIFIED", name: "Disqualified", color: "default" },
  ],
  project: [
    { id: "PLANNED", name: "Planned", color: "default" },
    { id: "IN_PROGRESS", name: "In progress", color: "blue" },
    { id: "ON_HOLD", name: "On hold", color: "gold" },
    { id: "COMPLETED", name: "Completed", color: "green" },
  ],
});

const everything = {
  pool: true,
  campaigns: true,
  correct: true,
  delete: true,
  settings: true,
  members: true,
};
const defaultRoles = (): RoleRules[] => [
  {
    ...everything,
    id: "SALES_REP",
    name: "Sales rep",
    scope: "OWN",
    create: "OWN",
    handOver: "TEAM",
    correct: false,
    settings: false,
    members: false,
  },
  {
    ...everything,
    id: "MANAGER",
    name: "Manager",
    scope: "TEAM",
    create: "TEAM",
    handOver: "TEAM",
    settings: false,
    members: false,
  },
  { ...everything, id: "ADMIN", name: "Admin", scope: "ALL", create: "ALL", handOver: "ALL" },
];
/** A role that one business added itself. */
const officeRole: RoleRules = {
  ...everything,
  id: "office",
  name: "Office assistant",
  scope: "ALL",
  create: "ALL",
  handOver: "NONE",
  correct: false,
  delete: false,
  settings: false,
  members: false,
};

const defaultSources = (): LeadSource[] =>
  (
    [
      ["WEBSITE", "Website form", "WEBSITE", false],
      ["PLATFORM", "Builderscrack", "PLATFORM", true],
      ["EMAIL", "Email", "MANUAL", false],
      ["PHONE", "Phone enquiry", "MANUAL", false],
      ["EVENT", "Event", "MANUAL", false],
      ["REFERRAL", "Referral", "MANUAL", true],
      ["PURCHASED_LIST", "Purchased list", "MANUAL", true],
    ] as const
  ).map(([id, name, kind, thirdParty]) => ({ id, name, kind, thirdParty, active: true }));

const enquiryTypes = (names: string[]): EnquiryTypeDef[] =>
  ENQUIRY_TYPES.map((id, i) => ({ id, name: names[i] ?? id, active: true }));
const services = (rows: [string, number, string?][]): Service[] =>
  rows.map(([name, price, unit], i) => ({ id: `s${String(i + 1)}`, name, price, unit, active: true }));
const packages = (list: Service[], rows: typeof QUOTE_TEMPLATES): QuotePackage[] =>
  rows.map((p, i) => ({
    id: `p${String(i + 1)}`,
    name: p.name,
    lines: p.lines.map((l) => ({
      serviceId: list.find((s) => s.name === l.description)!.id,
      quantity: l.quantity,
    })),
  }));
const fireServices = services(
  [...new Map(QUOTE_TEMPLATES.flatMap((p) => p.lines).map((l) => [l.description, l.price]))],
);
const signServices = services([
  ["Aluminium sign panel", 220, "m²"],
  ["Vinyl lettering", 45, "m"],
  ["Design proof", 150],
  ["Installer", 95, "hour"],
]);
const profiles: Record<string, Profile> = {
  t1: {
    name: "Harbourline Fire & Safety",
    legalName: "Harbourline Fire & Safety Limited",
    nzbn: "9429041234567",
    gstRegistered: true,
    gstNumber: "123-456-789",
    address: "12 Quay Street, Auckland Central, Auckland 1010",
    phone: "09 555 0101",
    email: "office@harbourline.example.co.nz",
    website: "harbourline.example.co.nz",
    bankAccount: "12-3456-0123456-00",
  },
  t2: {
    name: "Southern Sign Works",
    legalName: "Southern Sign Works Limited",
    nzbn: "9429047654321",
    gstRegistered: false,
    address: "48 Moorhouse Avenue, Addington, Christchurch 8011",
    phone: "03 555 0177",
    email: "hello@southernsigns.example.co.nz",
  },
};
const billing = (nextInvoice: number): Billing => ({
  quotePrefix: "Q-",
  nextQuote: 2001,
  quoteValidDays: 30,
  quoteTerms:
    "Prices exclude GST unless shown otherwise. A 30% deposit is due on acceptance, and the balance on completion.",
  invoicePrefix: "INV-",
  nextInvoice,
  paymentDays: 20,
  invoiceNote: "Please use the invoice number as the reference.",
});

export function seed(): Db {
  return structuredClone<Db>({
    users: USERS,
    teams: TEAMS,
    sources: { t1: defaultSources(), t2: defaultSources() },
    profiles,
    enquiryTypes: {
      t1: enquiryTypes(["Installation", "Maintenance", "Inspection or testing", "Training", "Other"]),
      t2: enquiryTypes(["New sign", "Repair", "Site measure", "Vehicle wrap", "Other"]),
    },
    services: { t1: fireServices, t2: signServices },
    packages: {
      t1: packages(fireServices, QUOTE_TEMPLATES),
      t2: [
        {
          id: "p1",
          name: "Shopfront sign",
          lines: [
            { serviceId: "s1", quantity: 4 },
            { serviceId: "s2", quantity: 6 },
            { serviceId: "s3", quantity: 1 },
            { serviceId: "s4", quantity: 3 },
          ],
        },
      ],
    },
    billing: { t1: billing(1003), t2: billing(1001) },
    roles: { t1: [...defaultRoles(), officeRole], t2: defaultRoles() },
    memberships: [
      ...MEMBERSHIPS.map((m, i) => ({
        ...m,
        status: "ACTIVE" as const,
        lastActiveAt: ago(i % 3, i),
      })),
      {
        tenantId: "t1",
        userId: "lena",
        role: "SALES_REP",
        teamId: "wlg",
        status: "INVITED",
        invitedAt: ago(2),
      },
    ],
    ...modules,
    lifecycles: Object.fromEntries(TENANTS.map((x) => [x.id, defaultLifecycles()])),
    leads,
    accounts,
    contacts: contacts.map((c) =>
      ["c1", "c3", "c4", "c6", "d1"].includes(c.id)
        ? {
            ...c,
            consent: { EMAIL: "SUBSCRIBED", SMS: c.id === "c3" ? undefined : "SUBSCRIBED" },
          }
        : c,
    ),
    stageChanges: leads.flatMap(historyOf),
    activities,
    tasks,
    meetings,
    invoices,
    files,
    quotes: [],
    templates: TENANTS.flatMap(({ id }) =>
      templates.map((x, i) => ({
        ...x,
        id: `${id}-tpl${String(i)}`,
        tenantId: id,
        createdAt: ago(30),
      })),
    ),
    checklists: [],
    reviews: [],
    autoReview: TENANTS.map((x) => x.id),
    calendarUserIds: ["aroha", "ben", "claire"],
    notifications: [
      {
        id: "n0",
        tenantId: "t1",
        createdAt: ago(0, 3),
        userId: "aroha",
        type: "INVOICE_OVERDUE",
        subject: "INV-1002",
        path: "/projects/j1",
      },
      {
        id: "n1",
        tenantId: "t1",
        createdAt: ago(0, 2),
        userId: "aroha",
        type: "TASK_DUE",
        subject: "Call Priya about the owners' decision",
        path: "/contacts/c1",
      },
      {
        id: "n2",
        tenantId: "t1",
        createdAt: ago(1),
        userId: "aroha",
        type: "RECORD_ASSIGNED",
        subject: "Priya Raman",
        path: "/leads/l2",
      },
      {
        id: "n3",
        tenantId: "t1",
        createdAt: ago(3),
        userId: "aroha",
        type: "RECORD_ASSIGNED",
        subject: "Anita Verma",
        path: "/leads/l3",
        readAt: ago(2),
      },
    ],
  });
}
