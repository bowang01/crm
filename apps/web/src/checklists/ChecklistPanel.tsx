import {
  ActionIcon,
  Alert,
  Button,
  Card,
  Checkbox,
  Group,
  Image,
  Loader,
  Modal,
  Stack,
  Text,
  TextInput,
  Title,
} from "@mantine/core";
import { useDisclosure } from "@mantine/hooks";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Check, Pencil, Trash2, X } from "lucide-react";
import { useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { getDownloadAttachmentUrl } from "../api/generated/endpoints/attachment-controller/attachment-controller";
import {
  getGetChecklistQueryKey,
  useGetChecklist,
  useReopenChecklist,
  useSaveChecklist,
  useSignChecklist,
} from "../api/generated/endpoints/checklist-controller/checklist-controller";
import type { ChecklistItemResponse, ChecklistResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDate } from "../shared/format";
import { refreshWork } from "../work/workCache";
import { readyToSign, withAdded, withoutItem, withRenamed, withTicked } from "./checklistItems";
import { useIsDemo } from "../shared/permissions/useMay";
import { SignaturePad, type SignaturePadHandle } from "./SignaturePad";

/** The checks of a project and the customer's sign-off (docs/adr/0010-delivery-wrap-up.md). */
export function ChecklistPanel({ projectId }: { projectId: string }) {
  const { t } = useTranslation();
  const checklist = useGetChecklist(projectId);

  return (
    <Card withBorder padding="lg">
      <Stack gap="sm">
        <Title order={4}>{t("checklist.title")}</Title>
        {checklist.isPending ? (
          <Loader size="sm" aria-label={t("common.loading")} />
        ) : checklist.isError ? (
          <Alert color="red">{t(apiErrorKey(checklist.error))}</Alert>
        ) : (
          <ChecklistBody projectId={projectId} checklist={checklist.data} />
        )}
      </Stack>
    </Card>
  );
}

function ChecklistBody({
  projectId,
  checklist,
}: {
  projectId: string;
  checklist: ChecklistResponse;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const signed = checklist.signOff !== undefined;
  const [editing, setEditing] = useState<number | undefined>();
  const [draft, setDraft] = useState("");
  const [added, setAdded] = useState("");
  const [signing, sign] = useDisclosure(false);
  // The signature is a picture stored as a file, and the demo business takes no files (docs/adr/0024)
  const demo = useIsDemo();

  const keep = (saved: ChecklistResponse) => {
    queryClient.setQueryData(getGetChecklistQueryKey(projectId), saved);
  };
  const onError = (error: unknown) => {
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    void queryClient.invalidateQueries({ queryKey: getGetChecklistQueryKey(projectId) });
  };
  const save = useSaveChecklist({ mutation: { onSuccess: keep, onError } });
  const reopen = useReopenChecklist({
    mutation: {
      onSuccess: (saved) => {
        keep(saved);
        notifications.show({ color: "green", message: t("checklist.reopened") });
        void refreshWork(queryClient);
      },
      onError,
    },
  });
  const saveItems = (items: ChecklistItemResponse[]) => {
    save.mutate({ projectId, data: { items, version: checklist.version } });
  };
  const rename = (index: number) => {
    const text = draft.trim();
    // An unchanged text needs no save, which would only bump the version
    if (text !== checklist.items[index]?.text) {
      saveItems(withRenamed(checklist.items, index, text));
    }
    setEditing(undefined);
  };

  return (
    <>
      {!checklist.saved && (
        <Text size="xs" c="dimmed">
          {t("checklist.unsavedHint")}
        </Text>
      )}
      {checklist.items.length === 0 && (
        <Text size="sm" c="dimmed">
          {t("checklist.empty")}
        </Text>
      )}
      <Stack gap={6}>
        {checklist.items.map((item, index) => (
          <Group key={`${String(index)}-${item.text}`} gap="xs" wrap="nowrap">
            {editing === index ? (
              <>
                <TextInput
                  size="xs"
                  style={{ flex: 1 }}
                  value={draft}
                  maxLength={200}
                  aria-label={t("checklist.edit")}
                  autoFocus
                  onChange={(event) => {
                    setDraft(event.currentTarget.value);
                  }}
                  onKeyDown={(event) => {
                    if (event.key === "Enter" && draft.trim() !== "") {
                      event.preventDefault();
                      rename(index);
                    } else if (event.key === "Escape") {
                      setEditing(undefined);
                    }
                  }}
                />
                {/* Save where the pencil is and cancel where the bin is: once saved the row shows the bin
                    again, so a second click on save must not land on it and remove the check */}
                <ActionIcon
                  variant="subtle"
                  aria-label={t("checklist.save")}
                  disabled={draft.trim() === ""}
                  onClick={() => {
                    rename(index);
                  }}
                >
                  <Check size={16} />
                </ActionIcon>
                <ActionIcon
                  variant="subtle"
                  color="gray"
                  aria-label={t("common.cancel")}
                  onClick={() => {
                    setEditing(undefined);
                  }}
                >
                  <X size={16} />
                </ActionIcon>
              </>
            ) : (
              <>
                <Checkbox
                  style={{ flex: 1 }}
                  label={item.text}
                  checked={item.done}
                  disabled={signed || save.isPending}
                  onChange={(event) => {
                    saveItems(withTicked(checklist.items, index, event.currentTarget.checked));
                  }}
                />
                {!signed && (
                  <>
                    <ActionIcon
                      variant="subtle"
                      color="gray"
                      aria-label={t("checklist.edit")}
                      onClick={() => {
                        setEditing(index);
                        setDraft(item.text);
                      }}
                    >
                      <Pencil size={14} />
                    </ActionIcon>
                    <ActionIcon
                      variant="subtle"
                      color="red"
                      aria-label={t("checklist.remove")}
                      onClick={() => {
                        saveItems(withoutItem(checklist.items, index));
                      }}
                    >
                      <Trash2 size={14} />
                    </ActionIcon>
                  </>
                )}
              </>
            )}
          </Group>
        ))}
      </Stack>
      {!signed && (
        <Group gap="xs" align="flex-end">
          <TextInput
            size="xs"
            style={{ flex: 1 }}
            label={t("checklist.add")}
            placeholder={t("checklist.addPlaceholder")}
            value={added}
            maxLength={200}
            onChange={(event) => {
              setAdded(event.currentTarget.value);
            }}
          />
          <Button
            size="xs"
            variant="default"
            disabled={added.trim() === "" || checklist.items.length >= 30}
            loading={save.isPending}
            onClick={() => {
              saveItems(withAdded(checklist.items, added.trim()));
              setAdded("");
            }}
          >
            {t("checklist.addShort")}
          </Button>
        </Group>
      )}
      {checklist.signOff ? (
        <SignedOff
          signOff={checklist.signOff}
          mayReopen={checklist.mayReopen}
          reopening={reopen.isPending}
          onReopen={() => {
            modals.openConfirmModal({
              title: t("checklist.reopen"),
              children: <Text size="sm">{t("checklist.reopenConfirm")}</Text>,
              labels: { confirm: t("checklist.reopen"), cancel: t("common.cancel") },
              onConfirm: () => {
                reopen.mutate({ projectId, data: { version: checklist.version } });
              },
            });
          }}
        />
      ) : (
        <Group>
          <Button
            size="xs"
            disabled={demo || !checklist.saved || !readyToSign(checklist.items)}
            onClick={sign.open}
          >
            {t("checklist.signNow")}
          </Button>
          {demo ? (
            <Text size="xs" c="dimmed">
              {t("demo.uploadsOff")}
            </Text>
          ) : (
            (!checklist.saved || !readyToSign(checklist.items)) && (
              <Text size="xs" c="dimmed">
                {t("checklist.finishFirst")}
              </Text>
            )
          )}
        </Group>
      )}
      <SignModal
        projectId={projectId}
        version={checklist.version}
        opened={signing}
        onClose={sign.close}
        onSigned={keep}
      />
    </>
  );
}

function SignedOff({
  signOff,
  mayReopen,
  reopening,
  onReopen,
}: {
  signOff: NonNullable<ChecklistResponse["signOff"]>;
  mayReopen: boolean;
  reopening: boolean;
  onReopen: () => void;
}) {
  const { t } = useTranslation();
  const formatDate = useFormatDate();
  return (
    <Stack gap="xs">
      <Alert color="teal" title={t("checklist.signed")}>
        <Text size="sm">
          {t("checklist.signedBy", {
            name: signOff.signerName,
            date: formatDate(signOff.signedAt),
          })}
        </Text>
        <Text size="xs" c="dimmed">
          {t("checklist.signedHint")}
        </Text>
      </Alert>
      <Image
        src={getDownloadAttachmentUrl(signOff.signatureFileId)}
        alt={t("checklist.signature")}
        h={90}
        w="auto"
        fit="contain"
        style={{ alignSelf: "flex-start", border: "1px solid var(--mantine-color-gray-3)" }}
      />
      {mayReopen && (
        <Group>
          <Button size="xs" variant="default" loading={reopening} onClick={onReopen}>
            {t("checklist.reopen")}
          </Button>
        </Group>
      )}
    </Stack>
  );
}

function SignModal(props: {
  projectId: string;
  version: number;
  opened: boolean;
  onClose: () => void;
  onSigned: (saved: ChecklistResponse) => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const pad = useRef<SignaturePadHandle>(null);
  const [name, setName] = useState("");
  const [hasInk, setHasInk] = useState(false);
  const [problem, setProblem] = useState<"name" | "signature" | undefined>();
  const sign = useSignChecklist({
    mutation: {
      onSuccess: (saved) => {
        props.onSigned(saved);
        notifications.show({ color: "green", message: t("checklist.signedDone") });
        void refreshWork(queryClient);
        setName("");
        props.onClose();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const submit = () => {
    if (name.trim() === "") {
      setProblem("name");
      return;
    }
    const png = pad.current?.toBase64() ?? "";
    if (png === "") {
      setProblem("signature");
      return;
    }
    setProblem(undefined);
    sign.mutate({
      projectId: props.projectId,
      data: { signerName: name.trim(), signaturePng: png, version: props.version },
    });
  };

  return (
    <Modal opened={props.opened} onClose={props.onClose} title={t("checklist.signTitle")} size="lg">
      <Stack>
        <Text size="sm">{t("checklist.signText")}</Text>
        <TextInput
          label={t("checklist.signer")}
          value={name}
          maxLength={200}
          error={problem === "name" ? t("checklist.signerRequired") : undefined}
          onChange={(event) => {
            setName(event.currentTarget.value);
          }}
        />
        <SignaturePad ref={pad} onChange={setHasInk} />
        {problem === "signature" && !hasInk && (
          <Text size="xs" c="red">
            {t("checklist.signatureRequired")}
          </Text>
        )}
        <Group justify="flex-end">
          <Button variant="default" onClick={props.onClose}>
            {t("common.cancel")}
          </Button>
          <Button loading={sign.isPending} onClick={submit}>
            {t("checklist.sign")}
          </Button>
        </Group>
      </Stack>
    </Modal>
  );
}
