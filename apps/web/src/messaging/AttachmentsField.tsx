import { ActionIcon, Button, FileButton, Group, Stack, Text } from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { Paperclip, X } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  removeMessageAttachment,
  uploadMessageAttachment,
} from "../api/generated/endpoints/message-attachment-controller/message-attachment-controller";
import type { MessageAttachmentResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useIsDemo } from "../shared/permissions/useMay";
import { attachmentLimitError, fileSize } from "./attachments";

/** Files for an email: uploaded at once, sent with the email by their ids (docs/adr/0018). */
export function AttachmentsField(props: {
  files: MessageAttachmentResponse[];
  onChange: (files: MessageAttachmentResponse[]) => void;
}) {
  const { t, i18n } = useTranslation();
  // The demo business takes no uploads (docs/adr/0024)
  const demo = useIsDemo();
  const [uploading, setUploading] = useState(false);
  const { files, onChange } = props;

  const add = async (adding: File[]) => {
    const limit = attachmentLimitError(files, adding);
    if (limit !== null) {
      notifications.show({ color: "red", message: t(limit) });
      return;
    }
    setUploading(true);
    const uploaded: MessageAttachmentResponse[] = [];
    try {
      for (const file of adding) {
        uploaded.push(await uploadMessageAttachment({ file }));
      }
    } catch (error: unknown) {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    } finally {
      setUploading(false);
      onChange([...files, ...uploaded]);
    }
  };

  return (
    <Stack gap={4}>
      {files.map((file) => (
        <Group key={file.id} gap="xs" wrap="nowrap">
          <Paperclip size={14} />
          <Text size="sm" truncate>
            {file.fileName}
          </Text>
          <Text size="xs" c="dimmed">
            {fileSize(file.sizeBytes, i18n.language)}
          </Text>
          <ActionIcon
            size="sm"
            variant="subtle"
            color="gray"
            aria-label={`${t("common.remove")}: ${file.fileName}`}
            onClick={() => {
              onChange(files.filter((other) => other.id !== file.id));
              // A file left behind is removed by the server after a day
              void removeMessageAttachment(file.id).catch(() => undefined);
            }}
          >
            <X size={14} />
          </ActionIcon>
        </Group>
      ))}
      {!demo && (
        <FileButton multiple onChange={(chosen) => void add(chosen)}>
          {(buttonProps) => (
            <Button
              {...buttonProps}
              size="compact-sm"
              variant="subtle"
              leftSection={<Paperclip size={14} />}
              loading={uploading}
              style={{ alignSelf: "flex-start" }}
            >
              {t("messaging.attach")}
            </Button>
          )}
        </FileButton>
      )}
    </Stack>
  );
}
