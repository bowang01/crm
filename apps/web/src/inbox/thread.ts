import type { LinkedTo } from "../api/generated/model";
import type { WorkSubject } from "../work/workCache";

/** The subject of an answer: "Re: " once, never twice. */
export function replySubject(subject: string | undefined): string {
  const text = (subject ?? "").trim();
  return /^re:/i.test(text) ? text : `Re: ${text}`.trim();
}

/** The record a reply is sent from: the lead, else the project, else the customer. */
export function replyRecord(linkedTo: LinkedTo | undefined): WorkSubject | undefined {
  if (linkedTo === undefined) return undefined;
  if (linkedTo.leadId !== undefined) return { leadId: linkedTo.leadId };
  if (linkedTo.projectId !== undefined) return { projectId: linkedTo.projectId };
  return { customerId: linkedTo.customerId };
}

/** Where the linked record opens: the lead, else the project, else the customer. */
export function recordPath(linkedTo: LinkedTo): string {
  if (linkedTo.leadId !== undefined) return `/leads/${linkedTo.leadId}`;
  if (linkedTo.projectId !== undefined) return `/projects/${linkedTo.projectId}`;
  return `/customers/${linkedTo.customerId}`;
}
