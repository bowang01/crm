import { ActionIcon, Button, FileButton, Group, Image, SimpleGrid, Text } from "@mantine/core";
import { modals } from "@mantine/modals";
import { FileText, Trash2, Upload } from "lucide-react";
import { useTranslation } from "react-i18next";
import { useTime } from "./format";
import type { Links } from "./model";
import { userName, useStore } from "./store";
import { toast } from "./toast";
import { Muted, Panel, useLater } from "./ui";

// Files stay in the browser: of a photo only a small copy, of other files only the name and size.

const PHOTO_SIZE = 640;

async function smallCopy(file: File): Promise<string | undefined> {
  if (!file.type.startsWith("image/")) return undefined;
  try {
    const bitmap = await createImageBitmap(file);
    const scale = Math.min(1, PHOTO_SIZE / Math.max(bitmap.width, bitmap.height));
    const canvas = document.createElement("canvas");
    canvas.width = bitmap.width * scale;
    canvas.height = bitmap.height * scale;
    canvas.getContext("2d")?.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    return canvas.toDataURL("image/jpeg", 0.7);
  } catch {
    // A picture format the browser cannot show is kept like any other file.
    return undefined;
  }
}

export function useUpload(links: Links) {
  const { t } = useTranslation();
  const { addFiles } = useStore();
  return async (files: File[]) => {
    if (files.length === 0) return;
    const rows = await Promise.all(
      files.map(async (f) => ({ name: f.name, size: f.size, image: await smallCopy(f) })),
    );
    addFiles(links, rows);
    toast.success(t("file.uploaded", { count: rows.length }));
  };
}

const sizeText = (bytes: number) =>
  bytes < 1e6 ? `${Math.max(1, Math.round(bytes / 1000))} KB` : `${(bytes / 1e6).toFixed(1)} MB`;

export function FilesPanel(props: { by: keyof Links; id: string; links?: Links }) {
  const { by, id, links } = props;
  const { t } = useTranslation();
  const time = useTime();
  const later = useLater();
  const { files, deleteFile } = useStore();
  const upload = useUpload(links ?? {});
  const rows = files.filter((f) => f[by] === id);
  const photos = rows.filter((f) => f.image);
  const others = rows.filter((f) => !f.image);
  const remove = (fileId: string, name: string) => (
    <ActionIcon
      variant="subtle"
      color="gray"
      aria-label={`${t("common.delete")}: ${name}`}
      onClick={() => {
        deleteFile(fileId);
        toast.success(t("file.deleted"));
      }}
    >
      <Trash2 size={16} />
    </ActionIcon>
  );

  return (
    <div
      onDragOver={(e) => links && e.preventDefault()}
      onDrop={(e) => {
        if (!links) return;
        e.preventDefault();
        void upload([...e.dataTransfer.files]);
      }}
    >
      <Panel
        title={t("file.title")}
        count={rows.length}
        extra={
          links && (
            <FileButton multiple onChange={(chosen) => void upload(chosen)}>
              {(button) => (
                <Button size="xs" variant="light" leftSection={<Upload size={14} />} {...button}>
                  {t("file.upload")}
                </Button>
              )}
            </FileButton>
          )
        }
      >
        {links && <p className="hint">{t("file.hint")}</p>}
        {rows.length === 0 && <Muted>{t("file.empty")}</Muted>}
        {photos.length > 0 && (
          <SimpleGrid cols={3} spacing="xs" mb="xs">
            {photos.map((f) => (
              <div key={f.id}>
                <Image
                  src={f.image}
                  alt={f.name}
                  h={76}
                  radius="md"
                  style={{ cursor: "zoom-in" }}
                  onClick={() =>
                    modals.open({
                      title: f.name,
                      size: "lg",
                      children: <Image src={f.image} alt={f.name} radius="md" />,
                    })
                  }
                />
                <Group justify="space-between" wrap="nowrap" gap={4}>
                  <Text size="xs" truncate title={f.name}>
                    {f.name}
                  </Text>
                  {links && remove(f.id, f.name)}
                </Group>
              </div>
            ))}
          </SimpleGrid>
        )}
        <ul className="rows">
          {others.map((f) => (
            <Group component="li" key={f.id} gap="sm" wrap="nowrap">
              <FileText size={20} />
              <div style={{ flex: 1, minWidth: 0 }}>
                <Text size="sm" fw={600} truncate>
                  {f.name}
                </Text>
                <Text size="xs" c="dimmed">
                  {[sizeText(f.size), userName(f.ownerId), time.date(f.createdAt)].join(", ")}
                </Text>
              </div>
              <Button size="compact-sm" variant="subtle" onClick={later}>
                {t("actions.download")}
              </Button>
              {links && remove(f.id, f.name)}
            </Group>
          ))}
        </ul>
      </Panel>
    </div>
  );
}
