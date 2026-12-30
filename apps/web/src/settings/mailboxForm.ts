import type { ConnectMailboxRequest } from "../api/generated/model";
import { ApiError, type ApiErrorKey } from "../api/http";

export type MailboxPresetValue = "GMAIL" | "OTHER";
export type MailSecurityValue = "TLS" | "STARTTLS";

/** What the member types into the mailbox form; ports stay text until they are sent. */
export interface MailboxFormValues {
  preset: MailboxPresetValue;
  emailAddress: string;
  username: string;
  password: string;
  imapHost: string;
  imapPort: string;
  imapSecurity: MailSecurityValue;
  smtpHost: string;
  smtpPort: string;
  smtpSecurity: MailSecurityValue;
}

export const EMPTY_MAILBOX_FORM: MailboxFormValues = {
  preset: "GMAIL",
  emailAddress: "",
  username: "",
  password: "",
  imapHost: "",
  imapPort: "993",
  imapSecurity: "TLS",
  smtpHost: "",
  smtpPort: "465",
  smtpSecurity: "TLS",
};

/** The usual port of each encryption, filled in when the member switches it. */
export function defaultPort(kind: "imap" | "smtp", security: MailSecurityValue): string {
  if (kind === "imap") return security === "TLS" ? "993" : "143";
  return security === "TLS" ? "465" : "587";
}

function port(value: string): number | undefined {
  const number = Number(value.trim());
  return Number.isInteger(number) && number >= 1 && number <= 65535 ? number : undefined;
}

export type MailboxFieldErrorKey =
  `mailboxSettings.errors.${"email" | "password" | "host" | "port"}`;

/** The i18n key of what is wrong with a field, or null. Gmail needs only the address and app password. */
export function mailboxFieldError(
  values: MailboxFormValues,
  field: keyof MailboxFormValues,
): MailboxFieldErrorKey | null {
  switch (field) {
    case "emailAddress":
      return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(values.emailAddress.trim())
        ? null
        : "mailboxSettings.errors.email";
    case "password":
      return values.password.trim() === "" ? "mailboxSettings.errors.password" : null;
    case "imapHost":
    case "smtpHost":
      return values.preset === "OTHER" && values[field].trim() === ""
        ? "mailboxSettings.errors.host"
        : null;
    case "imapPort":
    case "smtpPort":
      return values.preset === "OTHER" && port(values[field]) === undefined
        ? "mailboxSettings.errors.port"
        : null;
    default:
      return null;
  }
}

/** The request to send: the servers only for another host, the username only when it differs. */
export function mailboxRequest(values: MailboxFormValues): ConnectMailboxRequest {
  const email = values.emailAddress.trim();
  const username = values.username.trim();
  const base: ConnectMailboxRequest = {
    preset: values.preset,
    emailAddress: email,
    password: values.password,
    ...(username !== "" && username.toLowerCase() !== email.toLowerCase() ? { username } : {}),
  };
  if (values.preset === "GMAIL") return base;
  return {
    ...base,
    imapHost: values.imapHost.trim(),
    imapPort: port(values.imapPort),
    imapSecurity: values.imapSecurity,
    smtpHost: values.smtpHost.trim(),
    smtpPort: port(values.smtpPort),
    smtpSecurity: values.smtpSecurity,
  };
}

const SIGN_IN_CODES = [
  "AUTH_FAILED",
  "HOST_UNREACHABLE",
  "HOST_NOT_ALLOWED",
  "TLS_REQUIRED",
  "TIMEOUT",
  "NO_INBOX",
  "SERVER_ERROR",
] as const;

type SignInCode = (typeof SIGN_IN_CODES)[number];
export type SignInKey = `mailboxSettings.signIn.${SignInCode}`;

function signInCode(value: string | undefined): SignInCode {
  return SIGN_IN_CODES.find((code) => code === value) ?? "SERVER_ERROR";
}

/** The message for a failed connect: the server's reason when it gave one, else the general error. */
export function mailboxErrorKey(error: unknown, fallback: ApiErrorKey): SignInKey | ApiErrorKey {
  if (error instanceof ApiError && error.code === "MAILBOX_SIGN_IN_FAILED") {
    return `mailboxSettings.signIn.${signInCode(error.detail)}`;
  }
  return fallback;
}

/** The text of the last failure the sync noted; the same reasons as signing in. */
export function lastErrorKey(code: string | undefined): SignInKey | undefined {
  return code === undefined ? undefined : `mailboxSettings.signIn.${signInCode(code)}`;
}
