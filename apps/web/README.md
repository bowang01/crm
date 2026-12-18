# apps/web

React + TypeScript frontend (Vite, Mantine, TanStack Query, React Router, react-i18next). Rules: docs/frontend-conventions.md. Library choices: docs/adr/0001-initial-architecture.md.

## Run (Docker)

In the repo root: `docker compose up -d --build web`, then open http://localhost:8082. nginx serves the app and passes /api/ to the api container. If 8082 is taken: `WEB_PORT=8083 docker compose up -d --build web`.

## Checks

- `pnpm install` once, then `pnpm lint && pnpm typecheck && pnpm test && pnpm build`
- `pnpm format`: fix formatting
- `pnpm gen:api`: regenerate src/api/generated from apps/api/openapi/crm-api.json after an API change, and commit it

## Layout

- src/app: providers, routes, theme, query client
- src/shared: layout and pages used by several features
- src/i18n: English texts (`en.ts`), including every API error code
- src/api: `http.ts` (the fetch function the generated client uses: cookie, CSRF header, ApiError) and `generated/` (never edit by hand)
- src/<feature>: one folder per feature, e.g. src/home
- src/test: test setup and helpers
