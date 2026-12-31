/**
 * The one-time set-up link of a new business admin (docs/adr/0017). The token goes after "#", so it never reaches
 * a server or proxy log; the set-up page sends it in the request body.
 */
export const ACCOUNT_SETUP_PATH = "/account-setup";

export function setupLinkUrl(origin: string, token: string): string {
  return `${origin}${ACCOUNT_SETUP_PATH}#${token}`;
}

/** The password rules of the server (AccountSetupService.checkPassword): 12 characters, at most 72 bytes. */
export const MIN_PASSWORD_LENGTH = 12;
const MAX_PASSWORD_BYTES = 72;

export function passwordFits(password: string): boolean {
  return (
    password.length >= MIN_PASSWORD_LENGTH &&
    password.trim() !== "" &&
    new TextEncoder().encode(password).length <= MAX_PASSWORD_BYTES
  );
}

/** The token from the address's hash, or undefined when there is none. */
export function readSetupToken(hash: string): string | undefined {
  const token = hash.replace(/^#/, "").trim();
  return token === "" ? undefined : token;
}
