-- The public demo business (docs/adr/0024-landing-page-and-demo-business.md): one tenant marked as demo, which
-- visitors enter from the landing page without a password. Nothing it sends leaves the system.
ALTER TABLE tenants ADD COLUMN demo boolean NOT NULL DEFAULT false;

-- At most one demo business
CREATE UNIQUE INDEX ux_tenants_demo ON tenants (demo) WHERE demo;

COMMENT ON COLUMN tenants.demo IS 'True for the public demo business: visitors enter it from the landing page, its email, SMS and campaigns are not delivered, and uploads, integrations and member changes are refused. At most one.';
