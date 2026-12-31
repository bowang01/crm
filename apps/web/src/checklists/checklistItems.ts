import type { ChecklistItemResponse } from "../api/generated/model";

/** Every check is ticked and there is at least one: the customer may sign. */
export function readyToSign(items: ChecklistItemResponse[]): boolean {
  return items.length > 0 && items.every((item) => item.done);
}

/** The list with one check changed, removed or added; the whole list is what the server saves. */
export function withTicked(items: ChecklistItemResponse[], index: number, done: boolean) {
  return items.map((item, i) => (i === index ? { ...item, done } : item));
}

export function withRenamed(items: ChecklistItemResponse[], index: number, text: string) {
  return items.map((item, i) => (i === index ? { ...item, text } : item));
}

export function withoutItem(items: ChecklistItemResponse[], index: number) {
  return items.filter((_, i) => i !== index);
}

export function withAdded(items: ChecklistItemResponse[], text: string) {
  return [...items, { text, done: false }];
}
