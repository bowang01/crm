import { Box, Button, Group, Stack, Text } from "@mantine/core";
import { forwardRef, useCallback, useEffect, useImperativeHandle, useRef, useState } from "react";
import { useTranslation } from "react-i18next";

export interface SignaturePadHandle {
  /** The drawing as base64 of a PNG, without the data: prefix; empty when nothing was drawn. */
  toBase64: () => string;
}

const WIDTH = 600;
const HEIGHT = 220;

/** A box the customer signs in with a finger, pen or mouse. Plain canvas, no library (docs/adr/0010). */
export const SignaturePad = forwardRef<SignaturePadHandle, { onChange: (hasInk: boolean) => void }>(
  function SignaturePad({ onChange }, ref) {
    const { t } = useTranslation();
    const canvas = useRef<HTMLCanvasElement>(null);
    const drawing = useRef(false);
    const [hasInk, setHasInk] = useState(false);

    useEffect(() => {
      const context = canvas.current?.getContext("2d");
      if (!context) return;
      context.lineWidth = 3;
      context.lineCap = "round";
      context.lineJoin = "round";
      context.strokeStyle = "#111111";
    }, []);

    const point = (event: React.PointerEvent<HTMLCanvasElement>) => {
      const box = event.currentTarget.getBoundingClientRect();
      return {
        x: ((event.clientX - box.left) / box.width) * WIDTH,
        y: ((event.clientY - box.top) / box.height) * HEIGHT,
      };
    };
    const ink = useCallback(
      (value: boolean) => {
        setHasInk(value);
        onChange(value);
      },
      [onChange],
    );

    useImperativeHandle(ref, () => ({
      toBase64: () => (hasInk ? (canvas.current?.toDataURL("image/png").split(",")[1] ?? "") : ""),
    }));

    return (
      <Stack gap="xs">
        <Box
          style={{
            border: "1px solid var(--mantine-color-gray-4)",
            borderRadius: 4,
            background: "white",
          }}
        >
          <canvas
            ref={canvas}
            width={WIDTH}
            height={HEIGHT}
            role="img"
            aria-label={t("checklist.signature")}
            style={{ width: "100%", height: "auto", touchAction: "none", display: "block" }}
            onPointerDown={(event) => {
              const context = event.currentTarget.getContext("2d");
              if (!context) return;
              event.currentTarget.setPointerCapture(event.pointerId);
              drawing.current = true;
              const { x, y } = point(event);
              context.beginPath();
              context.moveTo(x, y);
              // A tap leaves a dot
              context.lineTo(x + 0.01, y);
              context.stroke();
              ink(true);
            }}
            onPointerMove={(event) => {
              if (!drawing.current) return;
              const context = event.currentTarget.getContext("2d");
              if (!context) return;
              const { x, y } = point(event);
              context.lineTo(x, y);
              context.stroke();
            }}
            onPointerUp={() => {
              drawing.current = false;
            }}
            onPointerCancel={() => {
              drawing.current = false;
            }}
          />
        </Box>
        <Group justify="space-between">
          <Text size="xs" c="dimmed">
            {t("checklist.signature")}
          </Text>
          <Button
            size="xs"
            variant="subtle"
            disabled={!hasInk}
            onClick={() => {
              const context = canvas.current?.getContext("2d");
              context?.clearRect(0, 0, WIDTH, HEIGHT);
              ink(false);
            }}
          >
            {t("checklist.clear")}
          </Button>
        </Group>
      </Stack>
    );
  },
);
