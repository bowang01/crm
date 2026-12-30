import { describe, expect, it } from "vitest";
import { ApiError } from "../api/http";
import {
  defaultPort,
  EMPTY_MAILBOX_FORM,
  lastErrorKey,
  type MailboxFormValues,
  mailboxErrorKey,
  mailboxFieldError,
  mailboxRequest,
} from "./mailboxForm";

const gmail: MailboxFormValues = {
  ...EMPTY_MAILBOX_FORM,
  emailAddress: " info@acme.co.nz ",
  password: "abcd efgh ijkl mnop",
  imapHost: "left.over",
};

const other: MailboxFormValues = {
  ...EMPTY_MAILBOX_FORM,
  preset: "OTHER",
  emailAddress: "info@acme.co.nz",
  username: "acme-info",
  password: "pw",
  imapHost: " mail.host.co.nz ",
  imapPort: "993",
  smtpHost: "mail.host.co.nz",
  smtpPort: "587",
  smtpSecurity: "STARTTLS",
};

describe("mailbox form", () => {
  it("sends only the address and app password for Gmail", () => {
    expect(mailboxRequest(gmail)).toEqual({
      preset: "GMAIL",
      emailAddress: "info@acme.co.nz",
      password: "abcd efgh ijkl mnop",
    });
  });

  it("sends both servers and the sign-in name for another host", () => {
    expect(mailboxRequest(other)).toEqual({
      preset: "OTHER",
      emailAddress: "info@acme.co.nz",
      username: "acme-info",
      password: "pw",
      imapHost: "mail.host.co.nz",
      imapPort: 993,
      imapSecurity: "TLS",
      smtpHost: "mail.host.co.nz",
      smtpPort: 587,
      smtpSecurity: "STARTTLS",
    });
  });

  it("leaves out a sign-in name that is the address", () => {
    expect(mailboxRequest({ ...other, username: "INFO@acme.co.nz" })).not.toHaveProperty(
      "username",
    );
  });

  it("asks for servers only for another host", () => {
    expect(mailboxFieldError(gmail, "imapHost")).toBeNull();
    expect(mailboxFieldError({ ...other, smtpHost: " " }, "smtpHost")).toBe(
      "mailboxSettings.errors.host",
    );
    expect(mailboxFieldError({ ...other, imapPort: "70000" }, "imapPort")).toBe(
      "mailboxSettings.errors.port",
    );
    expect(mailboxFieldError({ ...gmail, emailAddress: "info" }, "emailAddress")).toBe(
      "mailboxSettings.errors.email",
    );
    expect(mailboxFieldError({ ...gmail, password: "" }, "password")).toBe(
      "mailboxSettings.errors.password",
    );
  });

  it("fills in the usual port of each encryption", () => {
    expect(defaultPort("imap", "STARTTLS")).toBe("143");
    expect(defaultPort("smtp", "STARTTLS")).toBe("587");
    expect(defaultPort("smtp", "TLS")).toBe("465");
  });

  it("shows the reason the mail server gave", () => {
    const refused = new ApiError(422, { code: "MAILBOX_SIGN_IN_FAILED", detail: "AUTH_FAILED" });
    const odd = new ApiError(422, { code: "MAILBOX_SIGN_IN_FAILED", detail: "something" });
    const other = new ApiError(503, { code: "INTEGRATION_NOT_CONFIGURED" });

    expect(mailboxErrorKey(refused, "errors.UNKNOWN")).toBe("mailboxSettings.signIn.AUTH_FAILED");
    expect(mailboxErrorKey(odd, "errors.UNKNOWN")).toBe("mailboxSettings.signIn.SERVER_ERROR");
    expect(mailboxErrorKey(other, "errors.INTEGRATION_NOT_CONFIGURED")).toBe(
      "errors.INTEGRATION_NOT_CONFIGURED",
    );
    expect(lastErrorKey("TIMEOUT")).toBe("mailboxSettings.signIn.TIMEOUT");
    expect(lastErrorKey(undefined)).toBeUndefined();
  });
});
