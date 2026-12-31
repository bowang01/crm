import { Drawer, Modal, type ModalProps } from "@mantine/core";
import { type ReactNode, useContext } from "react";
import { type FormPanelKind, FormPanelKindContext, type FormPanelState } from "./useFormPanel";

/**
 * Makes the FormPanels inside open as a drawer from the right (the record action rail) or, inside such a drawer,
 * as a dialog again, so a drawer never opens on top of a drawer.
 */
export function FormPanelKindProvider({
  kind,
  children,
}: {
  kind: FormPanelKind;
  children: ReactNode;
}) {
  return <FormPanelKindContext.Provider value={kind}>{children}</FormPanelKindContext.Provider>;
}

/** Dialog sizes and the drawer width that fits the same form; the activity drawer is "lg". */
function drawerSize(size: ModalProps["size"]): ModalProps["size"] {
  return size === undefined || size === "md" || size === "lg" ? "lg" : size;
}

/** A form's frame, opened and closed through useFormPanel: a dialog, or a drawer from the right. */
export function FormPanel(props: {
  panel: FormPanelState;
  title: ReactNode;
  size?: ModalProps["size"];
  children: ReactNode;
}) {
  const kind = useContext(FormPanelKindContext);
  const shared = {
    opened: props.panel.opened,
    onClose: props.panel.close,
    onExitTransitionEnd: props.panel.onClosed,
    title: props.title,
  };
  if (kind === "drawer") {
    return (
      <Drawer {...shared} position="right" size={drawerSize(props.size)}>
        {props.children}
      </Drawer>
    );
  }
  return (
    <Modal {...shared} size={props.size}>
      {props.children}
    </Modal>
  );
}
