import { createContext, useCallback, useEffect, useState } from "react";

export type FormPanelKind = "modal" | "drawer";

/** Whether FormPanels open as a dialog or as a drawer from the right (FormPanelKindProvider sets it). */
export const FormPanelKindContext = createContext<FormPanelKind>("modal");

/** What useFormPanel hands to FormPanel. */
export interface FormPanelState {
  opened: boolean;
  close: () => void;
  onClosed: () => void;
}

/**
 * The open state of a form the parent mounts to show it. It opens on the next frame, after the closed state was
 * drawn, so the opening transition runs (the drawer slides in, as the activity drawer does). `close` animates it out
 * and tells the parent (`onClose`) once that is over: use it after a save and for Cancel too.
 */
export function useFormPanel(onClose: () => void): { close: () => void; panel: FormPanelState } {
  const [opened, setOpened] = useState(false);
  useEffect(() => {
    const frame = requestAnimationFrame(() => {
      setOpened(true);
    });
    return () => {
      cancelAnimationFrame(frame);
    };
  }, []);
  const close = useCallback(() => {
    setOpened(false);
  }, []);
  return { close, panel: { opened, close, onClosed: onClose } };
}
