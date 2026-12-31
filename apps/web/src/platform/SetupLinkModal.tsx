import { Alert, Button, Code, CopyButton, Group, Modal, Stack, Text } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { setupLinkUrl } from "./setupLink";

interface SetupLinkModalProps {
  /** Empty: the modal is closed. */
  token: string | undefined;
  onClose: () => void;
}

/** Shows a new set-up link once: it is not stored, so it cannot be shown again (docs/adr/0017). */
export function SetupLinkModal({ token, onClose }: SetupLinkModalProps) {
  const { t } = useTranslation();
  const link = token === undefined ? "" : setupLinkUrl(window.location.origin, token);

  return (
    <Modal
      opened={token !== undefined}
      onClose={onClose}
      title={t("platform.link.title")}
      size="lg"
    >
      <Stack>
        <Text size="sm">{t("platform.link.intro")}</Text>
        <Code block style={{ wordBreak: "break-all" }}>
          {link}
        </Code>
        <Alert color="yellow">{t("platform.link.once")}</Alert>
        <Group justify="flex-end">
          <CopyButton value={link}>
            {({ copied, copy }) => (
              <Button variant="default" onClick={copy}>
                {t(copied ? "platform.link.copied" : "platform.link.copy")}
              </Button>
            )}
          </CopyButton>
          <Button onClick={onClose}>{t("common.close")}</Button>
        </Group>
      </Stack>
    </Modal>
  );
}
