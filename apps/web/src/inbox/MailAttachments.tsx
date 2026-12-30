import { Anchor, Group, Image, Modal, Paper, Stack, Text } from "@mantine/core";
import { Download, FileText, Image as ImageIcon } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import type { ThreadAttachment } from "../api/generated/model";
import { fileSize } from "../messaging/attachments";
import { attachmentUrl } from "./mailFrame";

/** The files of one email: a picture opens in a preview, a PDF in a new tab, anything else downloads. */
export function MailAttachments({ attachments }: { attachments: ThreadAttachment[] }) {
  const { t, i18n } = useTranslation();
  const [preview, setPreview] = useState<ThreadAttachment | null>(null);
  if (attachments.length === 0) return null;
  return (
    <Stack gap={4} mt={6}>
      {attachments.map((attachment) => {
        const picture = attachment.previewable && attachment.contentType.startsWith("image/");
        const pdf = attachment.previewable && attachment.contentType === "application/pdf";
        return (
          <Paper
            key={attachment.id}
            withBorder
            radius="sm"
            px={8}
            py={4}
            bg="var(--mantine-color-body)"
          >
            <Group gap={8} wrap="nowrap" justify="space-between">
              <Group gap={6} wrap="nowrap" style={{ minWidth: 0 }}>
                {picture ? <ImageIcon size={14} /> : <FileText size={14} />}
                {picture ? (
                  <Anchor
                    component="button"
                    type="button"
                    size="xs"
                    truncate
                    onClick={() => {
                      setPreview(attachment);
                    }}
                  >
                    {attachment.fileName}
                  </Anchor>
                ) : pdf ? (
                  <Anchor
                    href={attachmentUrl(attachment, true)}
                    target="_blank"
                    rel="noopener"
                    size="xs"
                    truncate
                  >
                    {attachment.fileName}
                  </Anchor>
                ) : (
                  <Text size="xs" truncate>
                    {attachment.fileName}
                  </Text>
                )}
                <Text size="xs" c="dimmed" style={{ flexShrink: 0 }}>
                  {fileSize(attachment.sizeBytes, i18n.language)}
                </Text>
              </Group>
              <Anchor
                href={attachmentUrl(attachment, false)}
                download={attachment.fileName}
                aria-label={t("inbox.downloadFile", { name: attachment.fileName })}
                c="dimmed"
              >
                <Download size={14} />
              </Anchor>
            </Group>
          </Paper>
        );
      })}
      <Modal
        opened={preview !== null}
        onClose={() => {
          setPreview(null);
        }}
        title={preview?.fileName}
        size="xl"
      >
        {preview !== null && (
          <Image
            src={attachmentUrl(preview, true)}
            alt={preview.fileName}
            fit="contain"
            mah="75vh"
          />
        )}
      </Modal>
    </Stack>
  );
}
