import {
  ActionIcon,
  Alert,
  Button,
  FileButton,
  Group,
  Image,
  Loader,
  Paper,
  Stack,
  Text,
} from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { ImagePlus, Trash2 } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getGetMySignatureQueryKey,
  useAddSignatureImage,
  useGetMySignature,
  useRemoveMySignature,
  useRemoveSignatureImage,
  useSaveMySignature,
} from "../api/generated/endpoints/signature-controller/signature-controller";
import type { SignatureResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useIsDemo } from "../shared/permissions/useMay";
import { EmailEditor } from "../shared/ui/EmailEditor";
import { useEmailEditor } from "../shared/ui/useEmailEditor";
import { isBlankHtml } from "../shared/ui/emailHtml";
import { PageHeader } from "../shared/ui/PageHeader";
import { SectionCard } from "../shared/ui/SectionCard";

const MAX_PICTURE_BYTES = 100 * 1024;
const MAX_PICTURES = 2;

/** Settings of the signed-in member in the current business: for now the email signature (docs/adr/0018). */
export function MySettingsPage() {
  const { t } = useTranslation();
  const signature = useGetMySignature();
  return (
    <Stack gap="lg">
      <PageHeader title={t("mySettings.title")} description={t("mySettings.description")} />
      {signature.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : signature.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(signature.error))}
            <Button size="xs" variant="default" onClick={() => void signature.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : (
        <SignatureCard signature={signature.data} />
      )}
    </Stack>
  );
}

function SignatureCard({ signature }: { signature: SignatureResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [dirty, setDirty] = useState(false);
  const editor = useEmailEditor({
    content: signature.bodyHtml ?? "",
    label: t("mySettings.signature"),
    onChange: () => {
      setDirty(true);
    },
  });
  const refresh = () => queryClient.invalidateQueries({ queryKey: getGetMySignatureQueryKey() });
  const failed = (error: unknown) => {
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
  };
  const save = useSaveMySignature({
    mutation: {
      onSuccess: (saved) => {
        // The server keeps only what it allows; show what was saved
        editor?.commands.setContent(saved.bodyHtml ?? "");
        setDirty(false);
        notifications.show({ color: "green", message: t("common.saved") });
        queryClient.setQueryData(getGetMySignatureQueryKey(), saved);
      },
      onError: failed,
    },
  });
  const remove = useRemoveMySignature({
    mutation: {
      onSuccess: () => {
        editor?.commands.setContent("");
        setDirty(false);
        notifications.show({ color: "green", message: t("common.deleted") });
        void refresh();
      },
      onError: failed,
    },
  });
  const addImage = useAddSignatureImage({
    mutation: {
      onSuccess: (image) => {
        editor?.chain().focus().setImage({ src: image.url }).run();
        void refresh();
      },
      onError: failed,
    },
  });
  const removeImage = useRemoveSignatureImage({
    mutation: {
      onSuccess: async () => {
        // The server took the picture out of the saved signature too
        await refresh();
        const fresh = queryClient.getQueryData<SignatureResponse>(getGetMySignatureQueryKey());
        editor?.commands.setContent(fresh?.bodyHtml ?? "");
        setDirty(false);
      },
      onError: failed,
    },
  });
  const html = editor?.getHTML() ?? "";
  const full = signature.images.length >= MAX_PICTURES;
  // The demo business takes no uploads (docs/adr/0024)
  const demo = useIsDemo();

  return (
    <SectionCard title={t("mySettings.signature")}>
      <Stack gap="md">
        <Text size="sm" c="dimmed">
          {t("mySettings.signatureHint")}
        </Text>
        <EmailEditor editor={editor} minHeight={140} />
        <Stack gap="xs">
          <Text fw={600} size="sm">
            {t("mySettings.pictures")}
          </Text>
          <Text size="xs" c="dimmed">
            {t("mySettings.picturesHint")}
          </Text>
          <Group gap="sm">
            {signature.images.map((image) => (
              <Paper key={image.id} withBorder p="xs">
                <Stack gap={6} align="center">
                  <Image src={image.url} alt="" h={56} w="auto" fit="contain" />
                  <Group gap={4}>
                    <Button
                      size="compact-xs"
                      variant="default"
                      onClick={() => editor?.chain().focus().setImage({ src: image.url }).run()}
                    >
                      {t("mySettings.insertPicture")}
                    </Button>
                    <ActionIcon
                      size="sm"
                      variant="subtle"
                      color="gray"
                      aria-label={t("common.delete")}
                      loading={removeImage.isPending}
                      onClick={() => {
                        removeImage.mutate({ id: image.id });
                      }}
                    >
                      <Trash2 size={14} />
                    </ActionIcon>
                  </Group>
                </Stack>
              </Paper>
            ))}
            {!demo && (
              <FileButton
                accept="image/png,image/jpeg"
                disabled={full}
                onChange={(file) => {
                  if (file === null) return;
                  if (file.size > MAX_PICTURE_BYTES) {
                    notifications.show({ color: "red", message: t("mySettings.pictureTooLarge") });
                    return;
                  }
                  addImage.mutate({ data: { file } });
                }}
              >
                {(buttonProps) => (
                  <Button
                    {...buttonProps}
                    size="xs"
                    variant="default"
                    leftSection={<ImagePlus size={14} />}
                    loading={addImage.isPending}
                    disabled={full}
                    title={full ? t("mySettings.pictureLimit") : undefined}
                  >
                    {t("mySettings.addPicture")}
                  </Button>
                )}
              </FileButton>
            )}
          </Group>
        </Stack>
        <Group justify="space-between">
          {signature.bodyHtml !== undefined ? (
            <Button
              variant="subtle"
              color="red"
              onClick={() => {
                modals.openConfirmModal({
                  title: t("mySettings.removeTitle"),
                  children: <Text size="sm">{t("mySettings.removeText")}</Text>,
                  labels: { confirm: t("mySettings.removeSignature"), cancel: t("common.cancel") },
                  confirmProps: { color: "red" },
                  onConfirm: () => {
                    remove.mutate();
                  },
                });
              }}
            >
              {t("mySettings.removeSignature")}
            </Button>
          ) : (
            <span />
          )}
          <Button
            loading={save.isPending}
            disabled={!dirty || isBlankHtml(html)}
            onClick={() => {
              save.mutate({ data: { bodyHtml: html } });
            }}
          >
            {t("common.save")}
          </Button>
        </Group>
      </Stack>
    </SectionCard>
  );
}
