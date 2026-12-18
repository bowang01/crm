import {
  ActionIcon,
  Alert,
  Button,
  Card,
  Checkbox,
  Group,
  Image,
  Modal,
  Progress,
  Rating,
  Text,
  Textarea,
  TextInput,
  Title,
} from "@mantine/core";
import { CircleCheck, Eraser, Plus, Send, Trash2 } from "lucide-react";
import { type PointerEvent, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { useParams } from "react-router";
import { useTime } from "./format";
import { type ChecklistItem, PROJECT_DONE } from "./model";
import { CustomerPage } from "./quotes";
import { useStore } from "./store";
import { toast } from "./toast";
import { Muted, NotFound, Panel, TextLink } from "./ui";

// The end of a project: the checklist, the signature of the customer and their review.

const DEFAULT_ITEMS = ["equipment", "installed", "tested", "clean", "explained"] as const;

export function ChecklistPanel({ projectId }: { projectId: string }) {
  const { t } = useTranslation();
  const time = useTime();
  const { checklists, saveChecklist, signChecklist } = useStore();
  const [adding, setAdding] = useState("");
  const [signature, setSignature] = useState<string>();
  const [name, setName] = useState("");
  const [signing, setSigning] = useState(false);
  const saved = checklists.find((x) => x.projectId === projectId);
  const items: ChecklistItem[] =
    saved?.items ??
    DEFAULT_ITEMS.map((key) => ({ text: t(`checklist.items.${key}`), isDone: false }));
  const done = items.filter((x) => x.isDone).length;
  const save = (next: ChecklistItem[]) => saveChecklist(projectId, next);
  const add = () => {
    if (!adding.trim()) return;
    save([...items, { text: adding.trim(), isDone: false }]);
    setAdding("");
  };

  return (
    <Panel title={t("checklist.title")} extra={<Muted>{`${done} / ${items.length}`}</Muted>}>
      <Progress
        mb="md"
        value={(done / Math.max(1, items.length)) * 100}
        aria-label={t("checklist.title")}
      />
      <ul className="task-list">
        {items.map((item, i) => (
          <li key={i}>
            <Checkbox
              label={item.text}
              checked={item.isDone}
              disabled={Boolean(saved?.signedAt)}
              onChange={() =>
                save(items.map((x, n) => (n === i ? { ...x, isDone: !x.isDone } : x)))
              }
            />
            {!saved?.signedAt && (
              <ActionIcon
                variant="subtle"
                color="gray"
                aria-label={`${t("common.delete")}: ${item.text}`}
                onClick={() => save(items.filter((_, n) => n !== i))}
              >
                <Trash2 size={16} />
              </ActionIcon>
            )}
          </li>
        ))}
      </ul>
      {saved?.signedAt ? (
        <Alert mt="md" color="teal" icon={<CircleCheck />} title={t("checklist.signed")}>
          {t("checklist.signedBy", {
            name: saved.signedBy ?? "",
            date: time.dateTime(saved.signedAt),
          })}
          <Image src={saved.signature} alt="" w={240} mt="xs" />
        </Alert>
      ) : (
        <>
          <Group mt="sm" gap="xs" wrap="nowrap">
            <TextInput
              flex={1}
              aria-label={t("checklist.add")}
              placeholder={t("checklist.add")}
              value={adding}
              onChange={(e) => setAdding(e.currentTarget.value)}
              onKeyDown={(e) => e.key === "Enter" && add()}
            />
            <Button variant="light" leftSection={<Plus size={14} />} onClick={add}>
              {t("checklist.addShort")}
            </Button>
          </Group>
          <Button mt="md" disabled={done < items.length} onClick={() => setSigning(true)}>
            {t("checklist.signNow")}
          </Button>
          <Modal
            opened={signing}
            onClose={() => setSigning(false)}
            size="lg"
            title={t("checklist.signature")}
          >
            <SignaturePad onChange={setSignature} />
            <Group mt="sm" align="flex-end">
              <TextInput
                flex={1}
                label={t("checklist.signer")}
                value={name}
                onChange={(e) => setName(e.currentTarget.value)}
              />
              <Button
                disabled={!signature || !name.trim()}
                onClick={() => {
                  if (!signature) return;
                  signChecklist(projectId, name.trim(), signature);
                  toast.success(t("checklist.signed"));
                }}
              >
                {t("checklist.sign")}
              </Button>
            </Group>
          </Modal>
          {done < items.length && (
            <Text size="sm" c="dimmed" mt="xs">
              {t("checklist.finishFirst")}
            </Text>
          )}
        </>
      )}
    </Panel>
  );
}

function SignaturePad({ onChange }: { onChange: (image?: string) => void }) {
  const { t } = useTranslation();
  const canvas = useRef<HTMLCanvasElement>(null);
  const drawing = useRef(false);
  const at = (e: PointerEvent<HTMLCanvasElement>): [number, number] => {
    const box = e.currentTarget.getBoundingClientRect();
    const { width, height } = e.currentTarget;
    return [
      ((e.clientX - box.left) / box.width) * width,
      ((e.clientY - box.top) / box.height) * height,
    ];
  };
  const stop = () => {
    if (!drawing.current) return;
    drawing.current = false;
    onChange(canvas.current?.toDataURL());
  };
  return (
    <div className="signature">
      <canvas
        ref={canvas}
        width={600}
        height={160}
        aria-label={t("checklist.signature")}
        onPointerDown={(e) => {
          const pen = e.currentTarget.getContext("2d");
          if (!pen) return;
          e.currentTarget.setPointerCapture(e.pointerId);
          drawing.current = true;
          pen.lineWidth = 2.5;
          pen.lineCap = "round";
          pen.beginPath();
          pen.moveTo(...at(e));
        }}
        onPointerMove={(e) => {
          if (!drawing.current) return;
          const pen = e.currentTarget.getContext("2d");
          pen?.lineTo(...at(e));
          pen?.stroke();
        }}
        onPointerUp={stop}
        onPointerCancel={stop}
      />
      <ActionIcon
        variant="default"
        aria-label={t("checklist.clear")}
        onClick={() => {
          canvas.current?.getContext("2d")?.clearRect(0, 0, 600, 160);
          onChange(undefined);
        }}
      >
        <Eraser size={16} />
      </ActionIcon>
    </div>
  );
}

/** Shown when the project is completed, or when a review was asked for. */
export function ReviewPanel({ projectId }: { projectId: string }) {
  const { t } = useTranslation();
  const time = useTime();
  const { reviews, projects, askReview } = useStore();
  const review = reviews.find((x) => x.projectId === projectId);
  const project = projects.find((x) => x.id === projectId);
  if (!review && project?.status !== PROJECT_DONE) return null;
  return (
    <Panel title={t("review.title")}>
      {review?.rating ? (
        <>
          <Rating value={review.rating} readOnly />
          <Text size="sm" mt="xs" className="entry-text">
            {review.comment}
          </Text>
        </>
      ) : review ? (
        <>
          <Text size="sm">{t("review.asked", { date: time.date(review.createdAt) })}</Text>
          <Text size="sm" mt={4}>
            <TextLink plain to={`/customer/review/${review.id}`}>
              {t("quote.open")}
            </TextLink>
          </Text>
        </>
      ) : (
        <Button
          size="xs"
          variant="light"
          leftSection={<Send size={14} />}
          onClick={() => {
            askReview(projectId);
            toast.success(t("review.sent"));
          }}
        >
          {t("review.ask")}
        </Button>
      )}
    </Panel>
  );
}

export function CustomerReview() {
  const { t } = useTranslation();
  const { id } = useParams();
  const { reviews, projects, answerReview } = useStore();
  const [rating, setRating] = useState(0);
  const [comment, setComment] = useState("");
  const review = reviews.find((x) => x.id === id);
  if (!review) return <NotFound back={{ to: "/projects", label: t("project.title") }} />;
  return (
    <CustomerPage back={`/projects/${review.projectId}`}>
      <Card padding="xl">
        <Title order={1} fz={24}>
          {t("review.question")}
        </Title>
        <Text c="dimmed" mb="lg">
          {projects.find((x) => x.id === review.projectId)?.name}
        </Text>
        {review.rating ? (
          <Alert color="teal" icon={<CircleCheck />}>
            {t("review.thanks")}
          </Alert>
        ) : (
          <>
            <Rating size="xl" value={rating} onChange={setRating} />
            <Textarea
              my="md"
              rows={4}
              label={t("review.comment")}
              value={comment}
              onChange={(e) => setComment(e.currentTarget.value)}
            />
            <Button
              style={{ alignSelf: "flex-start" }}
              disabled={rating === 0}
              onClick={() => answerReview(review.id, rating, comment)}
            >
              {t("actions.send")}
            </Button>
          </>
        )}
      </Card>
    </CustomerPage>
  );
}
