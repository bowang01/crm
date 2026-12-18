-- Names of stages, lead sources, enquiry types, services and standard quotes are unique per tenant
-- with case ignored, as the settings pages check them (docs/database-schema.md, Settings tables).
-- Services had no unique name before.

DROP INDEX ux_lifecycle_stages_kind_name;
CREATE UNIQUE INDEX ux_lifecycle_stages_kind_name ON lifecycle_stages (tenant_id, kind, lower(name)) WHERE deleted_at IS NULL;

DROP INDEX ux_lead_sources_name;
CREATE UNIQUE INDEX ux_lead_sources_name ON lead_sources (tenant_id, lower(name)) WHERE deleted_at IS NULL;

DROP INDEX ux_enquiry_types_name;
CREATE UNIQUE INDEX ux_enquiry_types_name ON enquiry_types (tenant_id, lower(name)) WHERE deleted_at IS NULL;

DROP INDEX ix_services_name;
CREATE UNIQUE INDEX ux_services_name ON services (tenant_id, lower(name)) WHERE deleted_at IS NULL;

DROP INDEX ux_quote_packages_name;
CREATE UNIQUE INDEX ux_quote_packages_name ON quote_packages (tenant_id, lower(name)) WHERE deleted_at IS NULL;
