import { Text } from "@mantine/core";

/**
 * A field label with a short hint on the same line: "Remind me (You get a notification at this time.)". Use it
 * instead of `description` for a field that sits next to another one, so both inputs stay on one line; a long hint
 * goes under the input instead (inputWrapperOrder label, input, description, error).
 */
export function HintLabel({ label, hint }: { label: string; hint: string }) {
  return (
    <>
      {label}{" "}
      <Text span size="xs" c="dimmed" fw={400}>
        ({hint})
      </Text>
    </>
  );
}
