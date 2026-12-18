# Build stage: install with the lockfile and build the static files.
# The generated API client is committed, so the build does not need the backend spec.
FROM node:25-alpine AS build
WORKDIR /app
RUN npm install -g pnpm@12.29.0
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml ./
RUN pnpm install --frozen-lockfile
COPY . .
RUN pnpm build

# Run stage: nginx (stable branch) serves the files and passes /api/ to the backend
FROM nginx:1.30-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
