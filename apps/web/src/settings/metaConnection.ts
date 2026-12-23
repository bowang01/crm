/**
 * Connecting Facebook in a small window (docs/adr/0013-lead-ad-intake.md). Facebook sends the admin back to the
 * callback page, which posts the code to the API and tells the settings page the outcome over a BroadcastChannel:
 * the window's opener may be gone after a visit to facebook.com, a channel of the same origin is not.
 */
export const META_POPUP_NAME = "crm-meta-connect";
export const META_CHANNEL_NAME = "crm-meta-connection";
export const META_CALLBACK_PATH = "/settings/meta/callback";
/**
 * Marks the small window, so the callback page knows to close instead of loading the app in it. Session storage
 * belongs to the window and survives the visit to facebook.com; window.name may be cleared on the way.
 */
const POPUP_MARK = "crm-meta-popup";

/** Marks a window the app just opened, while it is still blank and of this origin. */
export function markPopup(popup: Window) {
  try {
    popup.sessionStorage.setItem(POPUP_MARK, "1");
  } catch {
    // Storage refused: the callback page then acts as in the app's own tab
  }
}

/** True once in the window markPopup marked; the mark is removed. */
export function takePopupMark(): boolean {
  try {
    const marked = window.sessionStorage.getItem(POPUP_MARK) === "1";
    window.sessionStorage.removeItem(POPUP_MARK);
    return marked;
  } catch {
    return false;
  }
}

export type MetaConnectionResult = "connected" | "failed";

export type MetaCallback = { kind: "complete"; code: string; state: string } | { kind: "failed" };

/** What the callback page should do with the address Facebook sent the admin back to. */
export function readMetaCallback(params: URLSearchParams): MetaCallback {
  const code = params.get("code")?.trim() ?? "";
  const state = params.get("state")?.trim() ?? "";
  // Facebook adds error (and error_reason) when the admin cancels or consent fails
  if (params.has("error") || code === "" || state === "") return { kind: "failed" };
  return { kind: "complete", code, state };
}

export function isMetaConnectionResult(value: unknown): value is MetaConnectionResult {
  return value === "connected" || value === "failed";
}

/** Tells every open settings page of this app how connecting ended. */
export function announceMetaResult(result: MetaConnectionResult) {
  if (typeof BroadcastChannel === "undefined") return;
  const channel = new BroadcastChannel(META_CHANNEL_NAME);
  channel.postMessage(result);
  channel.close();
}

/** Calls onResult whenever a callback page announces an outcome; returns the function that stops listening. */
export function listenForMetaResult(onResult: (result: MetaConnectionResult) => void): () => void {
  if (typeof BroadcastChannel === "undefined") return () => undefined;
  const channel = new BroadcastChannel(META_CHANNEL_NAME);
  channel.onmessage = (event: MessageEvent) => {
    if (isMetaConnectionResult(event.data)) onResult(event.data);
  };
  return () => {
    channel.close();
  };
}
