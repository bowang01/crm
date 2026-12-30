import "@testing-library/jest-dom/vitest";
import "../i18n";
import { notifications } from "@mantine/notifications";
import { cleanup, configure } from "@testing-library/react";
import { afterEach, vi } from "vitest";

// Rendering the app shell with Mantine can take longer than the default 1 second on a busy machine
configure({ asyncUtilTimeout: 3000 });

afterEach(() => {
  cleanup();
  // The notifications store is global, so a message must not stay for the next test
  notifications.clean();
});

// Browser APIs that jsdom lacks but Mantine uses (https://mantine.dev/guides/vitest/)
const originalGetComputedStyle = window.getComputedStyle.bind(window);
window.getComputedStyle = (element) => originalGetComputedStyle(element);
window.HTMLElement.prototype.scrollIntoView = () => undefined;

// Layout functions that the email editor (ProseMirror) asks for; jsdom has no layout, so everything is empty
const emptyRects = () => Object.assign([], { item: () => null }) as unknown as DOMRectList;
const emptyRect = () => new DOMRect(0, 0, 0, 0);
Range.prototype.getClientRects = emptyRects;
Range.prototype.getBoundingClientRect = emptyRect;
Element.prototype.getClientRects = emptyRects;
document.elementFromPoint = () => null;

Object.defineProperty(window, "matchMedia", {
  writable: true,
  value: vi.fn().mockImplementation((query: string) => ({
    // Tests run as a wide desktop screen: an empty query and "at least this wide" queries match,
    // "at most this wide" ones do not. So mantine-datatable shows every column and the full menu shows
    matches: query === "" || (query.includes("min-width") && !query.includes("max-width")),
    media: query,
    onchange: null,
    addListener: vi.fn(),
    removeListener: vi.fn(),
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
    dispatchEvent: vi.fn(),
  })),
});

class ResizeObserverStub {
  observe(): void {}
  unobserve(): void {}
  disconnect(): void {}
}
window.ResizeObserver = ResizeObserverStub;
