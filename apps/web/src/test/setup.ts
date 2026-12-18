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

Object.defineProperty(window, "matchMedia", {
  writable: true,
  value: vi.fn().mockImplementation((query: string) => ({
    // Like browsers, an empty query matches: mantine-datatable shows columns without a media query that way
    matches: query === "",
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
