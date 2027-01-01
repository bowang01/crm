# 0016 Production on the shared VPS

- Date: 2026-12-25
- Status: Proposed

## Context

- ADR 0001 plans one Hostinger KVM VPS with Caddy for HTTPS in front of web (nginx), api and PostgreSQL, and a GitHub Actions pipeline that builds images, pushes them to GHCR and deploys over SSH
- The VPS (KVM 2: 2 vCPU, 8 GB memory, 100 GB disk) already runs several other projects. One of them, `global-nginx` (project `proxy`), holds ports 80 and 443 and terminates HTTPS for all of them. A second HTTPS proxy cannot listen on the same ports
- After stopping two unused databases and adding 4 GB swap the VPS has about 2.7 GB of memory available. The api has no container limit, and its heap is sized from the memory it sees, which would be the whole VPS
- The CRM was still in development when this was decided, so deploys were started by hand from the develop branch. Since main carries the releases (develop is merged into it when a release is ready), every push to main deploys (2026-12-31). Secrets are to be kept in GitHub, not typed on the server
- The repository is public
- Before the first production deployment docs/architecture.md asks for the real client address behind the proxies and for no secrets of public addresses in access logs

## Decision

This replaces the Caddy proxy and the GHCR and SSH pipeline of ADR 0001 for now; the rest of ADR 0001 stands.

- **global-nginx instead of Caddy.** global-nginx is its own repository and project (`proxy`): it renders one server block per site from environment variables and gets the certificates from Let's Encrypt. The CRM becomes one more site there, `crm.bowang.tech` with the upstream `crm-web:80`; that change is made in the global-nginx repository after the CRM runs. Nothing of the CRM listens on a host port: the web service, called `crm-web`, joins the network `proxy` of global-nginx, and the api and the database stay on the CRM's own network. Compose registers a service name on every network the service joins, so the service on the shared network must not be called just `web`: other projects there would reach the CRM now and then. The api is reached as `crm-api` for the same reason in the other direction
- **The production compose file is in the repository**: `deploy/docker-compose.prod.yml`, without secrets. Every value comes from environment variables. The database password is required; an integration without its values stays switched off
- **Deploy on a push to main with Hostinger's GitHub Action.** `.github/workflows/deploy.yml` runs on every push to main and can still be started by hand (Run workflow, choosing main or develop), to deploy again or to try develop. A push needs no approval: merging develop into main is the decision to release. It passes the compose file and the values from the secrets and variables of the GitHub environment `production` to `hostinger/deploy-on-vps` (pinned to a commit), which deploys the project `crm` through Hostinger's API. The environment allows only develop and main, and keeps the secrets away from other workflows. The VPS builds the commit the run started from
- **The VPS builds the images from the repository.** The build contexts are Git addresses of this public repository at the deployed branch (`CRM_GIT_REF`), with `pull_policy: build`, so every deploy builds the code of that branch whether or not Hostinger keeps a copy of the repository. No registry and no login on the VPS. Building takes about 2 GB of memory for a few minutes, which the VPS can give with its swap
- **Memory limits.** api 1 GB with the heap at 60% of it (`-XX:MaxRAMPercentage=60`), PostgreSQL 768 MB, web 128 MB. The rest of the VPS stays with the other projects
- **Real client address.** In the prod profile Tomcat reads `X-Forwarded-For` and `X-Forwarded-Proto` (`server.request.header.forwarded.strategy: web-server`) and trusts only private addresses as proxies, which the Docker networks are. global-nginx must overwrite `X-Forwarded-For` with the address it sees, so a client cannot choose its own; the web container appends its own and passes it on
- **Public paths are not logged.** Intake keys and webhook secrets are in the path of `/api/v1/public/`, and the tokens of the quote and review pages in `/q/` and `/r/`. The web container logs `/api/v1/public/` requests without their path; the pages end at `/index.html`, which is what it logs. global-nginx logs the full request line, so it must not log these paths for `crm.bowang.tech`
- **Two layers of nginx, on purpose.** global-nginx only routes the domain to the CRM and terminates HTTPS, as for the other projects. The nginx in the web container serves the built React files and passes `/api/` to the api on the CRM's own network, the same in development and production
- **Health from outside.** The web container passes `/actuator/health` to the api (status only, no details), so `https://crm.bowang.tech/actuator/health` shows whether the api is up
- **What global-nginx needs for the CRM** (in its own repository, after the CRM is deployed, because nginx does not start while an upstream name cannot be resolved):
  - the site: `crm` in `SITES`, `CRM_DOMAIN=crm.bowang.tech`, `CRM_UPSTREAM=crm-web:80`, in its compose file and its deploy workflow
  - `X-Forwarded-For $remote_addr` instead of `$proxy_add_x_forwarded_for` in its templates. Today they keep what a client sent, so a client could choose its own address and get round the limits per address
  - no access log for `/api/v1/public/`, `/q/` and `/r/` of `crm.bowang.tech` (for example `location ~ ^/(api/v1/public|q|r)/ { access_log off; … }` for this site); today it logs every full request line

## Consequences

- Hostinger's action already deploys global-nginx the same way, with the values used for compose interpolation
- Deploying is one click in GitHub, and the secrets live only in GitHub and in the project of Hostinger's Docker Manager on the VPS
- A deploy builds on the VPS: slower than pulling an image, and the other projects get less memory for a few minutes. Building in GitHub Actions and pulling from GHCR (ADR 0001) stays the plan for later; only the build contexts in the compose file change then
- After deploying, the workflow waits up to about 11 minutes for `https://crm.bowang.tech/actuator/health` to answer UP and fails the run otherwise, which sends GitHub's failure mail. It cannot tell which commit answers, and there is no rollback yet: roll back by deploying the previous commit by hand. Migrations run when the api starts and cannot be undone, so a release with a migration is best merged into main at a quiet time. web waits for a healthy api, so a deploy whose api does not start fails without updating web, but the old api container is already replaced
- The api trusts every private address as a proxy. Another project on the shared network could therefore call `crm-web` directly with a forged `X-Forwarded-For`; this matters only if a neighbour is broken into
- Passwords and secrets are passed as `KEY=value` lines: letters and digits only. `DB_PASSWORD` counts only when the database volume is created
- The Meta app's webhook is the platform's, set up once by whoever runs the server, and no business sees it: in the Meta app, Webhooks, object Page, field leadgen, callback URL `https://crm.bowang.tech/api/v1/public/meta/webhook` and verify token the value of `CRM_INTEGRATIONS_META_VERIFY_TOKEN`. Meta checks the address with a GET when it is saved, so the CRM must be running with that token first
- One more step outside the repository for every new public host or path: global-nginx
- Still open before real customer data is stored: nightly backups of the database and of `files-data` copied off the VPS (ADR 0001, 0005), the login limit per address (docs/architecture.md) and external uptime monitoring
- To check on the first deploy:
  - that the Docker on the VPS can build from a Git address (it needs `git` on the host)
  - that `crm.bowang.tech` is not proxied by Cloudflare (orange cloud): `$remote_addr` would then be Cloudflare, and every visitor would share one limit
- Not solved here: a production database starts empty, and only the dev profile creates businesses and users (DevDataSeeder). The first business and its admin need a way in before anyone can sign in
