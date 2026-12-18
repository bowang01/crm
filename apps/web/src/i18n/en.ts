/** English texts. Keys are grouped by feature; errors.<CODE> covers every code in docs/api-conventions.md. */
export const en = {
  app: {
    name: "Fernwork CRM",
    toggleNavigation: "Toggle navigation",
  },
  nav: {
    home: "Home",
  },
  home: {
    title: "Welcome",
    intro: "Customers, leads, quotes and projects will appear here.",
  },
  notFound: {
    title: "Page not found",
    text: "The page you opened does not exist or has moved.",
    back: "Back to home",
  },
  common: {
    loading: "Loading…",
    retry: "Try again",
    empty: "Nothing here yet.",
  },
  errors: {
    VALIDATION_FAILED: "Some fields need attention.",
    UNAUTHORIZED: "Please sign in again.",
    INVALID_CREDENTIALS: "The email or password is not correct.",
    FORBIDDEN: "Your role does not allow this.",
    TENANT_REQUIRED: "Choose a business to continue.",
    NOT_FOUND: "This record does not exist or you cannot open it.",
    CONFLICT: "This change is not possible in the record's current state.",
    CONCURRENCY_CONFLICT: "Someone else changed this record. Reload it and try again.",
    DUPLICATE_EMAIL: "Another customer already uses this email.",
    CUSTOMER_HAS_OPEN_WORK: "This customer still has open leads or unfinished projects.",
    LEAD_CLOSED: "This lead is closed and cannot change.",
    LEAD_WON: "A won lead cannot be corrected or deleted.",
    QUOTE_REQUIRED: "This lead needs a quote first.",
    IN_USE: "This is still in use and cannot be deleted.",
    ONLY_ADMIN: "You are the only admin, so your role cannot change.",
    CANNOT_DEACTIVATE_SELF: "You cannot deactivate yourself.",
    INTERNAL_ERROR: "Something went wrong. Please try again.",
    UNKNOWN: "Something went wrong. Please try again.",
  },
};
