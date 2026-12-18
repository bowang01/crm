-- Phase 1 tables. Design and rules: docs/database-schema.md
-- Foreign keys between business tables include tenant_id, so the database rejects a link to another tenant's record.

CREATE TABLE tenants (
    id         uuid NOT NULL,
    name       varchar(200) NOT NULL,
    plan       varchar(30) NOT NULL,
    status     varchar(30) NOT NULL,
    time_zone  varchar(60) NOT NULL DEFAULT 'Pacific/Auckland',
    currency   varchar(3) NOT NULL DEFAULT 'NZD',
    locale     varchar(10) NOT NULL DEFAULT 'en-NZ',
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    deleted_at timestamptz,
    version    integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_tenants PRIMARY KEY (id)
);

COMMENT ON TABLE tenants IS 'Customer businesses that use the CRM. Each one only sees its own data.';
COMMENT ON COLUMN tenants.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN tenants.name IS 'Business name.';
COMMENT ON COLUMN tenants.plan IS 'Subscription plan.';
COMMENT ON COLUMN tenants.status IS 'SUSPENDED tenants cannot be entered. Values: TRIAL, ACTIVE, SUSPENDED.';
COMMENT ON COLUMN tenants.time_zone IS 'IANA time zone for display and reminders, e.g. Pacific/Auckland.';
COMMENT ON COLUMN tenants.currency IS 'ISO 4217 code of the default currency.';
COMMENT ON COLUMN tenants.locale IS 'Language and format of dates and numbers, e.g. en-NZ.';
COMMENT ON COLUMN tenants.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN tenants.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN tenants.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN tenants.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE users (
    id                  uuid NOT NULL,
    email               varchar(256) NOT NULL,
    email_confirmed     boolean NOT NULL DEFAULT false,
    password_hash       text,
    access_failed_count integer NOT NULL DEFAULT 0,
    lockout_end         timestamptz,
    display_name        varchar(200) NOT NULL,
    is_active           boolean NOT NULL DEFAULT true,
    last_login_at       timestamptz,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    deleted_at          timestamptz,
    version             integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_users PRIMARY KEY (id)
);

CREATE UNIQUE INDEX ux_users_email ON users (lower(email));

COMMENT ON TABLE users IS 'People who can sign in. One row per person, shared by all their tenants.';
COMMENT ON COLUMN users.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN users.email IS 'Email address used to sign in. Unique across all tenants, ignoring upper and lower case.';
COMMENT ON COLUMN users.email_confirmed IS 'Whether the email address was verified.';
COMMENT ON COLUMN users.password_hash IS 'Hashed password. Null when only Microsoft or Google sign-in is used.';
COMMENT ON COLUMN users.access_failed_count IS 'Sign-in attempts since the last success or lockout.';
COMMENT ON COLUMN users.lockout_end IS 'Sign-in is refused until this time (UTC) after too many failures.';
COMMENT ON COLUMN users.display_name IS 'Name shown in the CRM.';
COMMENT ON COLUMN users.is_active IS 'False blocks sign-in to every tenant.';
COMMENT ON COLUMN users.last_login_at IS 'Last successful sign-in (UTC).';
COMMENT ON COLUMN users.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN users.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN users.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN users.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE user_logins (
    id         uuid NOT NULL,
    user_id    uuid NOT NULL,
    provider   varchar(30) NOT NULL,
    subject    varchar(256) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_user_logins PRIMARY KEY (id)
);

CREATE INDEX ix_user_logins_user_id ON user_logins (user_id);
CREATE UNIQUE INDEX ux_user_logins_provider_subject ON user_logins (provider, subject);

COMMENT ON TABLE user_logins IS 'Microsoft and Google accounts linked to a user.';
COMMENT ON COLUMN user_logins.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN user_logins.user_id IS 'User this sign-in belongs to.';
COMMENT ON COLUMN user_logins.provider IS 'Sign-in provider. Values: MICROSOFT, GOOGLE.';
COMMENT ON COLUMN user_logins.subject IS 'The person''s id at the provider.';
COMMENT ON COLUMN user_logins.created_at IS 'When the row was created (UTC).';

CREATE TABLE user_tokens (
    id         uuid NOT NULL,
    user_id    uuid NOT NULL,
    purpose    varchar(30) NOT NULL,
    token_hash varchar(128) NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_user_tokens PRIMARY KEY (id)
);

CREATE INDEX ix_user_tokens_user_id ON user_tokens (user_id);
CREATE UNIQUE INDEX ux_user_tokens_token_hash ON user_tokens (token_hash);

COMMENT ON TABLE user_tokens IS 'One-time links sent by email.';
COMMENT ON COLUMN user_tokens.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN user_tokens.user_id IS 'User this token belongs to.';
COMMENT ON COLUMN user_tokens.purpose IS 'What the link is for. Values: CONFIRM_EMAIL, RESET_PASSWORD.';
COMMENT ON COLUMN user_tokens.token_hash IS 'Hash of the token in the emailed link. The token itself is never stored.';
COMMENT ON COLUMN user_tokens.expires_at IS 'The link is valid until this time (UTC).';
COMMENT ON COLUMN user_tokens.used_at IS 'When the link was used (UTC). It works only once.';
COMMENT ON COLUMN user_tokens.created_at IS 'When the row was created (UTC).';

CREATE TABLE audit_logs (
    id          uuid NOT NULL,
    tenant_id   uuid NOT NULL,
    user_id     uuid,
    action      varchar(60) NOT NULL,
    entity_type varchar(30),
    entity_id   uuid,
    details     jsonb,
    ip_address  inet,
    occurred_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_audit_logs PRIMARY KEY (id)
);

CREATE INDEX ix_audit_logs_occurred_at ON audit_logs (tenant_id, occurred_at DESC);
CREATE INDEX ix_audit_logs_user_id ON audit_logs (user_id);

COMMENT ON TABLE audit_logs IS 'Security-relevant actions. Append-only: never changed or deleted.';
COMMENT ON COLUMN audit_logs.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN audit_logs.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN audit_logs.user_id IS 'User who did it. Null for background jobs.';
COMMENT ON COLUMN audit_logs.action IS 'What was done. LOGIN is written when a user enters a tenant; PERMISSION_CHANGE covers role rules, a member''s role and deactivation. Values: LOGIN, EXPORT, DELETE, PERMISSION_CHANGE, PURGE, STAGE_CORRECTION.';
COMMENT ON COLUMN audit_logs.entity_type IS 'Type of the affected record, if any. Values: TENANT, TENANT_MEMBERSHIP, ROLE, TEAM, CUSTOMER, LEAD, PROJECT, QUOTE, ACTIVITY, TASK, MEETING, ATTACHMENT.';
COMMENT ON COLUMN audit_logs.entity_id IS 'Id of the affected record. No foreign key, so the entry survives a purge.';
COMMENT ON COLUMN audit_logs.details IS 'Names of the changed fields. Never personal values.';
COMMENT ON COLUMN audit_logs.ip_address IS 'IP address of the request. Stored for sign-ins; null for other actions.';
COMMENT ON COLUMN audit_logs.occurred_at IS 'When it happened (UTC).';

CREATE TABLE tenant_settings (
    id                     uuid NOT NULL,
    tenant_id              uuid NOT NULL,
    legal_name             varchar(200),
    nzbn                   varchar(13),
    gst_registered         boolean NOT NULL DEFAULT true,
    gst_number             varchar(20),
    address                varchar(500),
    phone                  varchar(30),
    email                  varchar(256),
    website                varchar(300),
    bank_account           varchar(30),
    quote_prefix           varchar(10) NOT NULL,
    next_quote_number      integer NOT NULL DEFAULT 1,
    quote_valid_days       integer NOT NULL DEFAULT 30,
    quote_terms            text,
    invoice_prefix         varchar(10) NOT NULL,
    next_invoice_number    integer NOT NULL DEFAULT 1,
    payment_days           integer NOT NULL DEFAULT 20,
    invoice_note           text,
    new_customer_stage_id  uuid NOT NULL,
    won_customer_stage_id  uuid NOT NULL,
    show_returned_label    boolean NOT NULL DEFAULT true,
    show_resurrected_label boolean NOT NULL DEFAULT true,
    created_at             timestamptz NOT NULL DEFAULT now(),
    updated_at             timestamptz NOT NULL DEFAULT now(),
    deleted_at             timestamptz,
    created_by_id          uuid,
    version                integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_tenant_settings PRIMARY KEY (id),
    CONSTRAINT uq_tenant_settings_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT uq_tenant_settings_tenant UNIQUE (tenant_id)
);

CREATE INDEX ix_tenant_settings_new_customer_stage_id ON tenant_settings (tenant_id, new_customer_stage_id);
CREATE INDEX ix_tenant_settings_won_customer_stage_id ON tenant_settings (tenant_id, won_customer_stage_id);
CREATE INDEX ix_tenant_settings_created_by_id ON tenant_settings (tenant_id, created_by_id);

COMMENT ON TABLE tenant_settings IS 'Settings of a tenant: company profile shown on quotes, GST, numbering and lifecycle choices. One row per tenant. No personal information.';
COMMENT ON COLUMN tenant_settings.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN tenant_settings.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN tenant_settings.legal_name IS 'Registered company name.';
COMMENT ON COLUMN tenant_settings.nzbn IS 'New Zealand Business Number.';
COMMENT ON COLUMN tenant_settings.gst_registered IS 'False means the tenant charges no GST on quotes and invoices.';
COMMENT ON COLUMN tenant_settings.gst_number IS 'GST number shown on quotes and invoices.';
COMMENT ON COLUMN tenant_settings.address IS 'Business address.';
COMMENT ON COLUMN tenant_settings.phone IS 'Business phone number.';
COMMENT ON COLUMN tenant_settings.email IS 'Business email address.';
COMMENT ON COLUMN tenant_settings.website IS 'Business website.';
COMMENT ON COLUMN tenant_settings.bank_account IS 'Bank account shown on invoices.';
COMMENT ON COLUMN tenant_settings.quote_prefix IS 'Prefix of quote numbers, e.g. Q-.';
COMMENT ON COLUMN tenant_settings.next_quote_number IS 'Next quote number. Taken and increased with the row locked.';
COMMENT ON COLUMN tenant_settings.quote_valid_days IS 'Days a quote stays valid.';
COMMENT ON COLUMN tenant_settings.quote_terms IS 'Terms printed on quotes.';
COMMENT ON COLUMN tenant_settings.invoice_prefix IS 'Prefix of invoice numbers, e.g. INV-.';
COMMENT ON COLUMN tenant_settings.next_invoice_number IS 'Next invoice number. Taken and increased with the row locked.';
COMMENT ON COLUMN tenant_settings.payment_days IS 'Days until an invoice is due.';
COMMENT ON COLUMN tenant_settings.invoice_note IS 'Note sent with each invoice.';
COMMENT ON COLUMN tenant_settings.new_customer_stage_id IS 'Customer status of a new customer (kind CUSTOMER).';
COMMENT ON COLUMN tenant_settings.won_customer_stage_id IS 'Customer status after one of its leads is won (kind CUSTOMER).';
COMMENT ON COLUMN tenant_settings.show_returned_label IS 'Show the Returned label on customers who come back after finished work.';
COMMENT ON COLUMN tenant_settings.show_resurrected_label IS 'Show the Resurrected label on customers who come back after a lost quote.';
COMMENT ON COLUMN tenant_settings.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN tenant_settings.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN tenant_settings.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN tenant_settings.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN tenant_settings.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE roles (
    id                  uuid NOT NULL,
    tenant_id           uuid NOT NULL,
    name                varchar(100) NOT NULL,
    is_admin            boolean NOT NULL DEFAULT false,
    scope               varchar(30) NOT NULL,
    create_scope        varchar(30) NOT NULL,
    hand_over_scope     varchar(30) NOT NULL,
    can_use_pool        boolean NOT NULL DEFAULT false,
    can_use_campaigns   boolean NOT NULL DEFAULT false,
    can_correct_stage   boolean NOT NULL DEFAULT false,
    can_delete          boolean NOT NULL DEFAULT false,
    can_manage_settings boolean NOT NULL DEFAULT false,
    can_manage_members  boolean NOT NULL DEFAULT false,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    deleted_at          timestamptz,
    created_by_id       uuid,
    version             integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_roles PRIMARY KEY (id),
    CONSTRAINT uq_roles_tenant_id UNIQUE (tenant_id, id)
);

CREATE UNIQUE INDEX ux_roles_name ON roles (tenant_id, name) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX ux_roles_admin ON roles (tenant_id) WHERE is_admin AND deleted_at IS NULL;
CREATE INDEX ix_roles_created_by_id ON roles (tenant_id, created_by_id);

COMMENT ON TABLE roles IS 'Roles of a tenant and what their members may do. Admin is fixed.';
COMMENT ON COLUMN roles.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN roles.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN roles.name IS 'Role name. Unique per tenant.';
COMMENT ON COLUMN roles.is_admin IS 'The fixed Admin role: can do everything, cannot be changed or deleted. One per tenant.';
COMMENT ON COLUMN roles.scope IS 'Which leads, projects and customers members see and edit. Values: OWN, TEAM, ALL.';
COMMENT ON COLUMN roles.create_scope IS 'For whom members may create leads. Values: OWN, TEAM, ALL.';
COMMENT ON COLUMN roles.hand_over_scope IS 'To whom members may hand over work. Values: NONE, TEAM, ALL.';
COMMENT ON COLUMN roles.can_use_pool IS 'May take enquiries from the pool.';
COMMENT ON COLUMN roles.can_use_campaigns IS 'May use campaigns.';
COMMENT ON COLUMN roles.can_correct_stage IS 'May correct the stage of a lead.';
COMMENT ON COLUMN roles.can_delete IS 'May delete leads and customers.';
COMMENT ON COLUMN roles.can_manage_settings IS 'May change business settings, lifecycles, sources, price list and templates.';
COMMENT ON COLUMN roles.can_manage_members IS 'May invite members and change their role and team. Giving the Admin role needs is_admin.';
COMMENT ON COLUMN roles.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN roles.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN roles.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN roles.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN roles.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE tenant_memberships (
    id               uuid NOT NULL,
    tenant_id        uuid NOT NULL,
    user_id          uuid NOT NULL,
    role_id          uuid NOT NULL,
    team_id          uuid,
    status           varchar(30) NOT NULL,
    last_accessed_at timestamptz,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    deleted_at       timestamptz,
    created_by_id    uuid,
    version          integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_tenant_memberships PRIMARY KEY (id),
    CONSTRAINT uq_tenant_memberships_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT uq_tenant_memberships_user UNIQUE (tenant_id, user_id)
);

CREATE INDEX ix_tenant_memberships_user_id ON tenant_memberships (user_id);
CREATE INDEX ix_tenant_memberships_role_id ON tenant_memberships (tenant_id, role_id);
CREATE INDEX ix_tenant_memberships_team_id ON tenant_memberships (tenant_id, team_id);
CREATE INDEX ix_tenant_memberships_created_by_id ON tenant_memberships (tenant_id, created_by_id);

COMMENT ON TABLE tenant_memberships IS 'Which users belong to which tenant, with their role and team there.';
COMMENT ON COLUMN tenant_memberships.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN tenant_memberships.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN tenant_memberships.user_id IS 'The member. Unique per tenant, also when deleted.';
COMMENT ON COLUMN tenant_memberships.role_id IS 'The member''s role in this tenant.';
COMMENT ON COLUMN tenant_memberships.team_id IS 'The member''s team in this tenant. Null when in no team.';
COMMENT ON COLUMN tenant_memberships.status IS 'INACTIVE members cannot enter the tenant. Values: ACTIVE, INACTIVE.';
COMMENT ON COLUMN tenant_memberships.last_accessed_at IS 'Last time the user entered this tenant (UTC).';
COMMENT ON COLUMN tenant_memberships.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN tenant_memberships.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN tenant_memberships.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN tenant_memberships.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN tenant_memberships.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE teams (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    name          varchar(100) NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_teams PRIMARY KEY (id),
    CONSTRAINT uq_teams_tenant_id UNIQUE (tenant_id, id)
);

CREATE UNIQUE INDEX ux_teams_name ON teams (tenant_id, name) WHERE deleted_at IS NULL;
CREATE INDEX ix_teams_created_by_id ON teams (tenant_id, created_by_id);

COMMENT ON TABLE teams IS 'Teams of a tenant. Members whose role has team scope see the records of their team.';
COMMENT ON COLUMN teams.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN teams.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN teams.name IS 'Team name. Unique per tenant.';
COMMENT ON COLUMN teams.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN teams.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN teams.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN teams.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN teams.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE user_invitations (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    email         varchar(256) NOT NULL,
    name          varchar(200) NOT NULL,
    role_id       uuid NOT NULL,
    team_id       uuid,
    token_hash    varchar(128) NOT NULL,
    expires_at    timestamptz NOT NULL,
    sent_at       timestamptz NOT NULL DEFAULT now(),
    accepted_at   timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_user_invitations PRIMARY KEY (id),
    CONSTRAINT uq_user_invitations_tenant_id UNIQUE (tenant_id, id)
);

CREATE UNIQUE INDEX ux_user_invitations_token_hash ON user_invitations (token_hash);
CREATE UNIQUE INDEX ux_user_invitations_open_email ON user_invitations (tenant_id, lower(email)) WHERE accepted_at IS NULL AND deleted_at IS NULL;
CREATE INDEX ix_user_invitations_role_id ON user_invitations (tenant_id, role_id);
CREATE INDEX ix_user_invitations_team_id ON user_invitations (tenant_id, team_id);
CREATE INDEX ix_user_invitations_created_by_id ON user_invitations (tenant_id, created_by_id);

COMMENT ON TABLE user_invitations IS 'Invitations to join a tenant.';
COMMENT ON COLUMN user_invitations.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN user_invitations.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN user_invitations.email IS 'Email address the invitation was sent to.';
COMMENT ON COLUMN user_invitations.name IS 'Name of the person, used when they have no user yet.';
COMMENT ON COLUMN user_invitations.role_id IS 'Role the person gets.';
COMMENT ON COLUMN user_invitations.team_id IS 'Team the person joins. Null for no team.';
COMMENT ON COLUMN user_invitations.token_hash IS 'Hash of the token in the emailed link. The token itself is never stored.';
COMMENT ON COLUMN user_invitations.expires_at IS 'The invitation is valid until this time (UTC).';
COMMENT ON COLUMN user_invitations.sent_at IS 'When the invitation was last sent (UTC).';
COMMENT ON COLUMN user_invitations.accepted_at IS 'When it was accepted (UTC). Null while open.';
COMMENT ON COLUMN user_invitations.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN user_invitations.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN user_invitations.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN user_invitations.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN user_invitations.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE lifecycle_stages (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    kind          varchar(30) NOT NULL,
    name          varchar(100) NOT NULL,
    color         varchar(20) NOT NULL,
    position      integer NOT NULL,
    outcome       varchar(30),
    needs_quote   boolean NOT NULL DEFAULT false,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_lifecycle_stages PRIMARY KEY (id),
    CONSTRAINT uq_lifecycle_stages_tenant_id UNIQUE (tenant_id, id)
);

CREATE UNIQUE INDEX ux_lifecycle_stages_kind_name ON lifecycle_stages (tenant_id, kind, name) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX ux_lifecycle_stages_kind_outcome ON lifecycle_stages (tenant_id, kind, outcome) WHERE outcome IS NOT NULL AND deleted_at IS NULL;
CREATE INDEX ix_lifecycle_stages_created_by_id ON lifecycle_stages (tenant_id, created_by_id);

COMMENT ON TABLE lifecycle_stages IS 'Lead stages, project statuses and customer statuses that a tenant sets up.';
COMMENT ON COLUMN lifecycle_stages.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN lifecycle_stages.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN lifecycle_stages.kind IS 'Which lifecycle the stage belongs to. Values: LEAD, PROJECT, CUSTOMER.';
COMMENT ON COLUMN lifecycle_stages.name IS 'Name shown to users. Unique per tenant and kind.';
COMMENT ON COLUMN lifecycle_stages.color IS 'Colour name of the theme, e.g. blue.';
COMMENT ON COLUMN lifecycle_stages.position IS 'Order within the kind. Open lead stages are followed in this order.';
COMMENT ON COLUMN lifecycle_stages.outcome IS 'Fixed outcome, which cannot be deleted. Null for an open stage. Values: WON, LOST, DISQUALIFIED (LEAD), COMPLETED (PROJECT).';
COMMENT ON COLUMN lifecycle_stages.needs_quote IS 'LEAD only: a lead reaches this stage only when it has a quote.';
COMMENT ON COLUMN lifecycle_stages.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN lifecycle_stages.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN lifecycle_stages.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN lifecycle_stages.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN lifecycle_stages.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE lead_sources (
    id             uuid NOT NULL,
    tenant_id      uuid NOT NULL,
    name           varchar(100) NOT NULL,
    kind           varchar(30) NOT NULL,
    is_third_party boolean NOT NULL DEFAULT false,
    is_active      boolean NOT NULL DEFAULT true,
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    deleted_at     timestamptz,
    created_by_id  uuid,
    version        integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_lead_sources PRIMARY KEY (id),
    CONSTRAINT uq_lead_sources_tenant_id UNIQUE (tenant_id, id)
);

CREATE UNIQUE INDEX ux_lead_sources_name ON lead_sources (tenant_id, name) WHERE deleted_at IS NULL;
CREATE INDEX ix_lead_sources_created_by_id ON lead_sources (tenant_id, created_by_id);

COMMENT ON TABLE lead_sources IS 'Where customers and leads come from (Privacy Act 2020).';
COMMENT ON COLUMN lead_sources.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN lead_sources.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN lead_sources.name IS 'Source name. Unique per tenant.';
COMMENT ON COLUMN lead_sources.kind IS 'WEBSITE and PLATFORM deliver enquiries to the pool; MANUAL is chosen by hand. Values: MANUAL, WEBSITE, PLATFORM.';
COMMENT ON COLUMN lead_sources.is_third_party IS 'Collected by somebody else, so the person must be told (IPP3A).';
COMMENT ON COLUMN lead_sources.is_active IS 'A hidden source stays on old records but cannot be chosen.';
COMMENT ON COLUMN lead_sources.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN lead_sources.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN lead_sources.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN lead_sources.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN lead_sources.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE enquiry_types (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    name          varchar(100) NOT NULL,
    is_active     boolean NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_enquiry_types PRIMARY KEY (id),
    CONSTRAINT uq_enquiry_types_tenant_id UNIQUE (tenant_id, id)
);

CREATE UNIQUE INDEX ux_enquiry_types_name ON enquiry_types (tenant_id, name) WHERE deleted_at IS NULL;
CREATE INDEX ix_enquiry_types_created_by_id ON enquiry_types (tenant_id, created_by_id);

COMMENT ON TABLE enquiry_types IS 'What customers ask for.';
COMMENT ON COLUMN enquiry_types.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN enquiry_types.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN enquiry_types.name IS 'Type name. Unique per tenant.';
COMMENT ON COLUMN enquiry_types.is_active IS 'A hidden type stays on old records but cannot be chosen.';
COMMENT ON COLUMN enquiry_types.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN enquiry_types.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN enquiry_types.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN enquiry_types.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN enquiry_types.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE services (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    name          varchar(200) NOT NULL,
    unit          varchar(30),
    unit_price    numeric(18,2) NOT NULL,
    is_active     boolean NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_services PRIMARY KEY (id),
    CONSTRAINT uq_services_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_services_name ON services (tenant_id, name);
CREATE INDEX ix_services_created_by_id ON services (tenant_id, created_by_id);

COMMENT ON TABLE services IS 'Price list of a tenant.';
COMMENT ON COLUMN services.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN services.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN services.name IS 'Service name.';
COMMENT ON COLUMN services.unit IS 'Unit of the price, e.g. hour.';
COMMENT ON COLUMN services.unit_price IS 'Price for one unit, excluding GST.';
COMMENT ON COLUMN services.is_active IS 'A hidden service cannot be added to new quotes.';
COMMENT ON COLUMN services.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN services.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN services.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN services.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN services.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE quote_packages (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    name          varchar(200) NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_quote_packages PRIMARY KEY (id),
    CONSTRAINT uq_quote_packages_tenant_id UNIQUE (tenant_id, id)
);

CREATE UNIQUE INDEX ux_quote_packages_name ON quote_packages (tenant_id, name) WHERE deleted_at IS NULL;
CREATE INDEX ix_quote_packages_created_by_id ON quote_packages (tenant_id, created_by_id);

COMMENT ON TABLE quote_packages IS 'Standard quotes made from the price list.';
COMMENT ON COLUMN quote_packages.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN quote_packages.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN quote_packages.name IS 'Package name. Unique per tenant.';
COMMENT ON COLUMN quote_packages.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN quote_packages.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN quote_packages.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN quote_packages.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN quote_packages.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE quote_package_lines (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    package_id    uuid NOT NULL,
    service_id    uuid NOT NULL,
    line_no       integer NOT NULL,
    quantity      numeric(12,3) NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_quote_package_lines PRIMARY KEY (id),
    CONSTRAINT uq_quote_package_lines_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_quote_package_lines_package_id ON quote_package_lines (tenant_id, package_id);
CREATE INDEX ix_quote_package_lines_service_id ON quote_package_lines (tenant_id, service_id);
CREATE INDEX ix_quote_package_lines_created_by_id ON quote_package_lines (tenant_id, created_by_id);

COMMENT ON TABLE quote_package_lines IS 'Services in a standard quote.';
COMMENT ON COLUMN quote_package_lines.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN quote_package_lines.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN quote_package_lines.package_id IS 'Standard quote the line belongs to.';
COMMENT ON COLUMN quote_package_lines.service_id IS 'Service of the price list.';
COMMENT ON COLUMN quote_package_lines.line_no IS 'Order of the line.';
COMMENT ON COLUMN quote_package_lines.quantity IS 'Quantity of the service.';
COMMENT ON COLUMN quote_package_lines.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN quote_package_lines.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN quote_package_lines.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN quote_package_lines.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN quote_package_lines.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE customers (
    id                    uuid NOT NULL,
    tenant_id             uuid NOT NULL,
    name                  varchar(200) NOT NULL,
    company_name          varchar(200),
    job_title             varchar(100),
    phone                 varchar(30),
    email                 varchar(256),
    address_line1         varchar(200),
    address_line2         varchar(200),
    suburb                varchar(100),
    city                  varchar(100),
    postcode              varchar(10),
    country_code          varchar(2) NOT NULL DEFAULT 'NZ',
    stage_id              uuid,
    enquiry_type_id       uuid,
    source_id             uuid NOT NULL,
    source_detail         varchar(300),
    privacy_notice_status varchar(30) NOT NULL,
    privacy_notified_at   timestamptz,
    remark                text,
    owner_id              uuid,
    team_id               uuid,
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    deleted_at            timestamptz,
    created_by_id         uuid,
    version               integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_customers PRIMARY KEY (id),
    CONSTRAINT uq_customers_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_customers_owner_stage CHECK ((owner_id IS NULL) = (stage_id IS NULL)),
    CONSTRAINT ck_customers_team_owner CHECK (owner_id IS NOT NULL OR team_id IS NULL)
);

CREATE UNIQUE INDEX ux_customers_email ON customers (tenant_id, lower(email)) WHERE email IS NOT NULL AND deleted_at IS NULL;
CREATE INDEX ix_customers_name ON customers (tenant_id, name);
CREATE INDEX ix_customers_phone ON customers (tenant_id, phone);
CREATE INDEX ix_customers_stage_id ON customers (tenant_id, stage_id);
CREATE INDEX ix_customers_enquiry_type_id ON customers (tenant_id, enquiry_type_id);
CREATE INDEX ix_customers_source_id ON customers (tenant_id, source_id);
CREATE INDEX ix_customers_owner_id ON customers (tenant_id, owner_id);
CREATE INDEX ix_customers_team_id ON customers (tenant_id, team_id);
CREATE INDEX ix_customers_created_by_id ON customers (tenant_id, created_by_id);

COMMENT ON TABLE customers IS 'Everybody the business knows, from any source. One row is one person; the company is a detail.';
COMMENT ON COLUMN customers.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN customers.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN customers.name IS 'Name of the person.';
COMMENT ON COLUMN customers.company_name IS 'Company the person works for, if any.';
COMMENT ON COLUMN customers.job_title IS 'Job title.';
COMMENT ON COLUMN customers.phone IS 'Phone number.';
COMMENT ON COLUMN customers.email IS 'Email address. Unique per tenant, ignoring upper and lower case.';
COMMENT ON COLUMN customers.address_line1 IS 'Street address.';
COMMENT ON COLUMN customers.address_line2 IS 'Second address line.';
COMMENT ON COLUMN customers.suburb IS 'Suburb.';
COMMENT ON COLUMN customers.city IS 'Town or city.';
COMMENT ON COLUMN customers.postcode IS 'Postcode.';
COMMENT ON COLUMN customers.country_code IS 'ISO 3166 country code.';
COMMENT ON COLUMN customers.stage_id IS 'Customer status (kind CUSTOMER). Null while Enquiry only.';
COMMENT ON COLUMN customers.enquiry_type_id IS 'What the person asked about first.';
COMMENT ON COLUMN customers.source_id IS 'Where the personal data came from. Cannot change.';
COMMENT ON COLUMN customers.source_detail IS 'More about the source, e.g. the name of the event or list.';
COMMENT ON COLUMN customers.privacy_notice_status IS 'Whether the person was told that a third party supplied their data (IPP3A). Values: NOT_REQUIRED, PENDING, NOTIFIED.';
COMMENT ON COLUMN customers.privacy_notified_at IS 'When the person was told (UTC).';
COMMENT ON COLUMN customers.remark IS 'Free-text notes.';
COMMENT ON COLUMN customers.owner_id IS 'Responsible user. Null while the customer is Enquiry only, so every member can see it. Otherwise decides who can see the row: own, team or all.';
COMMENT ON COLUMN customers.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN customers.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN customers.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN customers.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN customers.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN customers.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE leads (
    id                    uuid NOT NULL,
    tenant_id             uuid NOT NULL,
    customer_id           uuid NOT NULL,
    name                  varchar(200) NOT NULL,
    person_name           varchar(200) NOT NULL,
    company_name          varchar(200),
    job_title             varchar(100),
    phone                 varchar(30),
    email                 varchar(256),
    stage_id              uuid NOT NULL,
    enquiry_type_id       uuid,
    description           text,
    site_address          varchar(500),
    wanted_date           date,
    amount                numeric(18,2),
    expected_close_date   date,
    closed_at             timestamptz,
    closed_reason         varchar(500),
    source_id             uuid NOT NULL,
    source_detail         varchar(300),
    privacy_notice_status varchar(30) NOT NULL,
    privacy_notified_at   timestamptz,
    owner_id              uuid NOT NULL,
    team_id               uuid,
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    deleted_at            timestamptz,
    created_by_id         uuid,
    version               integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_leads PRIMARY KEY (id),
    CONSTRAINT uq_leads_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_leads_created_at ON leads (tenant_id, created_at);
CREATE INDEX ix_leads_closed_at ON leads (tenant_id, closed_at);
CREATE INDEX ix_leads_email ON leads (tenant_id, lower(email));
CREATE INDEX ix_leads_customer_id ON leads (tenant_id, customer_id);
CREATE INDEX ix_leads_stage_id ON leads (tenant_id, stage_id);
CREATE INDEX ix_leads_enquiry_type_id ON leads (tenant_id, enquiry_type_id);
CREATE INDEX ix_leads_source_id ON leads (tenant_id, source_id);
CREATE INDEX ix_leads_owner_id ON leads (tenant_id, owner_id);
CREATE INDEX ix_leads_team_id ON leads (tenant_id, team_id);
CREATE INDEX ix_leads_created_by_id ON leads (tenant_id, created_by_id);

COMMENT ON TABLE leads IS 'Enquiries for one job, from the first contact to won, lost or disqualified.';
COMMENT ON COLUMN leads.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN leads.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN leads.customer_id IS 'Customer the lead is about. Stays when the customer is deleted.';
COMMENT ON COLUMN leads.name IS 'The job, used as the project name when the lead is won.';
COMMENT ON COLUMN leads.person_name IS 'Name of the person as given for this lead.';
COMMENT ON COLUMN leads.company_name IS 'Company as given for this lead.';
COMMENT ON COLUMN leads.job_title IS 'Job title as given for this lead.';
COMMENT ON COLUMN leads.phone IS 'Phone number as given for this lead.';
COMMENT ON COLUMN leads.email IS 'Email address as given for this lead. Not unique.';
COMMENT ON COLUMN leads.stage_id IS 'Current stage (kind LEAD).';
COMMENT ON COLUMN leads.enquiry_type_id IS 'What the customer asks for.';
COMMENT ON COLUMN leads.description IS 'What the customer wants done.';
COMMENT ON COLUMN leads.site_address IS 'Where the work is.';
COMMENT ON COLUMN leads.wanted_date IS 'When the customer wants it done.';
COMMENT ON COLUMN leads.amount IS 'Total of the newest quote, excluding GST. Null until there is a quote.';
COMMENT ON COLUMN leads.expected_close_date IS 'When the lead is expected to be won or lost.';
COMMENT ON COLUMN leads.closed_at IS 'When the lead reached WON, LOST or DISQUALIFIED (UTC).';
COMMENT ON COLUMN leads.closed_reason IS 'Why the lead was lost or disqualified.';
COMMENT ON COLUMN leads.source_id IS 'Where the personal data came from. Cannot change.';
COMMENT ON COLUMN leads.source_detail IS 'More about the source, e.g. the name of the event or list.';
COMMENT ON COLUMN leads.privacy_notice_status IS 'Whether the person was told that a third party supplied their data (IPP3A). Values: NOT_REQUIRED, PENDING, NOTIFIED.';
COMMENT ON COLUMN leads.privacy_notified_at IS 'When the person was told (UTC).';
COMMENT ON COLUMN leads.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN leads.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN leads.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN leads.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN leads.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN leads.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN leads.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE lead_stage_history (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    lead_id       uuid NOT NULL,
    from_stage_id uuid,
    to_stage_id   uuid NOT NULL,
    amount        numeric(18,2),
    reason        varchar(500),
    is_correction boolean NOT NULL DEFAULT false,
    changed_at    timestamptz NOT NULL DEFAULT now(),
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_lead_stage_history PRIMARY KEY (id),
    CONSTRAINT uq_lead_stage_history_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_lead_stage_history_lead_id ON lead_stage_history (tenant_id, lead_id, changed_at);
CREATE INDEX ix_lead_stage_history_from_stage_id ON lead_stage_history (tenant_id, from_stage_id);
CREATE INDEX ix_lead_stage_history_to_stage_id ON lead_stage_history (tenant_id, to_stage_id);
CREATE INDEX ix_lead_stage_history_created_by_id ON lead_stage_history (tenant_id, created_by_id);

COMMENT ON TABLE lead_stage_history IS 'Every stage change of a lead. The user who made it is created_by_id.';
COMMENT ON COLUMN lead_stage_history.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN lead_stage_history.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN lead_stage_history.lead_id IS 'Lead that changed.';
COMMENT ON COLUMN lead_stage_history.from_stage_id IS 'Stage before the change. Null when the lead was created.';
COMMENT ON COLUMN lead_stage_history.to_stage_id IS 'Stage after the change.';
COMMENT ON COLUMN lead_stage_history.amount IS 'The lead''s amount at that moment, excluding GST.';
COMMENT ON COLUMN lead_stage_history.reason IS 'Why the lead was lost or disqualified. Stays when the lead is reopened.';
COMMENT ON COLUMN lead_stage_history.is_correction IS 'Made to fix a mistake, outside the normal moves.';
COMMENT ON COLUMN lead_stage_history.changed_at IS 'When the stage changed (UTC).';
COMMENT ON COLUMN lead_stage_history.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN lead_stage_history.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN lead_stage_history.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN lead_stage_history.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN lead_stage_history.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE projects (
    id              uuid NOT NULL,
    tenant_id       uuid NOT NULL,
    customer_id     uuid NOT NULL,
    lead_id         uuid,
    name            varchar(200) NOT NULL,
    stage_id        uuid NOT NULL,
    enquiry_type_id uuid,
    description     text,
    site_address    varchar(500),
    amount          numeric(18,2),
    start_date      date,
    due_date        date,
    completed_at    timestamptz,
    owner_id        uuid NOT NULL,
    team_id         uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    deleted_at      timestamptz,
    created_by_id   uuid,
    version         integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_projects PRIMARY KEY (id),
    CONSTRAINT uq_projects_tenant_id UNIQUE (tenant_id, id)
);

CREATE UNIQUE INDEX ux_projects_lead_id ON projects (tenant_id, lead_id) WHERE lead_id IS NOT NULL AND deleted_at IS NULL;
CREATE INDEX ix_projects_completed_at ON projects (tenant_id, completed_at);
CREATE INDEX ix_projects_customer_id ON projects (tenant_id, customer_id);
CREATE INDEX ix_projects_stage_id ON projects (tenant_id, stage_id);
CREATE INDEX ix_projects_enquiry_type_id ON projects (tenant_id, enquiry_type_id);
CREATE INDEX ix_projects_owner_id ON projects (tenant_id, owner_id);
CREATE INDEX ix_projects_team_id ON projects (tenant_id, team_id);
CREATE INDEX ix_projects_created_by_id ON projects (tenant_id, created_by_id);

COMMENT ON TABLE projects IS 'Work for a customer, created by winning a lead or on its own.';
COMMENT ON COLUMN projects.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN projects.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN projects.customer_id IS 'Customer the work is for.';
COMMENT ON COLUMN projects.lead_id IS 'Lead that was won. Null for a project created on its own.';
COMMENT ON COLUMN projects.name IS 'Project name.';
COMMENT ON COLUMN projects.stage_id IS 'Current status (kind PROJECT).';
COMMENT ON COLUMN projects.enquiry_type_id IS 'Type of work.';
COMMENT ON COLUMN projects.description IS 'What is to be done.';
COMMENT ON COLUMN projects.site_address IS 'Where the work is.';
COMMENT ON COLUMN projects.amount IS 'The agreed amount, excluding GST.';
COMMENT ON COLUMN projects.start_date IS 'Planned start.';
COMMENT ON COLUMN projects.due_date IS 'Planned finish.';
COMMENT ON COLUMN projects.completed_at IS 'When the project reached COMPLETED (UTC).';
COMMENT ON COLUMN projects.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN projects.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN projects.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN projects.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN projects.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN projects.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN projects.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE quotes (
    id                uuid NOT NULL,
    tenant_id         uuid NOT NULL,
    customer_id       uuid NOT NULL,
    lead_id           uuid,
    project_id        uuid,
    quote_number      varchar(30) NOT NULL,
    title             varchar(300) NOT NULL,
    status            varchar(30) NOT NULL,
    issue_date        date NOT NULL,
    valid_until       date NOT NULL,
    gst_rate          numeric(5,4) NOT NULL,
    subtotal_excl_gst numeric(18,2) NOT NULL,
    gst_amount        numeric(18,2) NOT NULL,
    total_incl_gst    numeric(18,2) NOT NULL,
    note              text,
    owner_id          uuid NOT NULL,
    team_id           uuid,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    deleted_at        timestamptz,
    created_by_id     uuid,
    version           integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_quotes PRIMARY KEY (id),
    CONSTRAINT uq_quotes_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_quotes_has_link CHECK (num_nonnulls(lead_id, project_id) >= 1)
);

CREATE UNIQUE INDEX ux_quotes_number ON quotes (tenant_id, quote_number);
CREATE INDEX ix_quotes_customer_id ON quotes (tenant_id, customer_id);
CREATE INDEX ix_quotes_lead_id ON quotes (tenant_id, lead_id);
CREATE INDEX ix_quotes_project_id ON quotes (tenant_id, project_id);
CREATE INDEX ix_quotes_owner_id ON quotes (tenant_id, owner_id);
CREATE INDEX ix_quotes_team_id ON quotes (tenant_id, team_id);
CREATE INDEX ix_quotes_created_by_id ON quotes (tenant_id, created_by_id);

COMMENT ON TABLE quotes IS 'Quotes sent to a customer for a lead or a project.';
COMMENT ON COLUMN quotes.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN quotes.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN quotes.customer_id IS 'Customer the row belongs to.';
COMMENT ON COLUMN quotes.lead_id IS 'Lead of the same customer, if the row belongs to one.';
COMMENT ON COLUMN quotes.project_id IS 'Project of the same customer, if the row belongs to one. Filled for the rows of a lead when it is won.';
COMMENT ON COLUMN quotes.quote_number IS 'Quote number from the tenant''s prefix and counter. Unique per tenant, also when deleted.';
COMMENT ON COLUMN quotes.title IS 'What the quote is for.';
COMMENT ON COLUMN quotes.status IS 'Answer of the customer. Values: SENT, ACCEPTED, DECLINED.';
COMMENT ON COLUMN quotes.issue_date IS 'Date on the quote.';
COMMENT ON COLUMN quotes.valid_until IS 'Last day the quote can be accepted.';
COMMENT ON COLUMN quotes.gst_rate IS 'GST rate used, e.g. 0.1500, or 0 when the tenant is not registered. Old quotes keep their rate.';
COMMENT ON COLUMN quotes.subtotal_excl_gst IS 'Total excluding GST.';
COMMENT ON COLUMN quotes.gst_amount IS 'GST on the total.';
COMMENT ON COLUMN quotes.total_incl_gst IS 'Total including GST.';
COMMENT ON COLUMN quotes.note IS 'Note printed on the quote.';
COMMENT ON COLUMN quotes.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN quotes.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN quotes.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN quotes.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN quotes.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN quotes.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN quotes.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE quote_lines (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    quote_id      uuid NOT NULL,
    service_id    uuid,
    line_no       integer NOT NULL,
    description   varchar(500) NOT NULL,
    quantity      numeric(12,3) NOT NULL,
    unit_price    numeric(18,2) NOT NULL,
    line_total    numeric(18,2) NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_quote_lines PRIMARY KEY (id),
    CONSTRAINT uq_quote_lines_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_quote_lines_quote_id ON quote_lines (tenant_id, quote_id);
CREATE INDEX ix_quote_lines_service_id ON quote_lines (tenant_id, service_id);
CREATE INDEX ix_quote_lines_created_by_id ON quote_lines (tenant_id, created_by_id);

COMMENT ON TABLE quote_lines IS 'Lines of a quote.';
COMMENT ON COLUMN quote_lines.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN quote_lines.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN quote_lines.quote_id IS 'Quote the line belongs to.';
COMMENT ON COLUMN quote_lines.service_id IS 'Service of the price list. Null for a free-text line.';
COMMENT ON COLUMN quote_lines.line_no IS 'Order of the line.';
COMMENT ON COLUMN quote_lines.description IS 'Text of the line, copied from the service.';
COMMENT ON COLUMN quote_lines.quantity IS 'Quantity.';
COMMENT ON COLUMN quote_lines.unit_price IS 'Price for one, excluding GST.';
COMMENT ON COLUMN quote_lines.line_total IS 'Quantity times price, excluding GST.';
COMMENT ON COLUMN quote_lines.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN quote_lines.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN quote_lines.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN quote_lines.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN quote_lines.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE activities (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    customer_id   uuid NOT NULL,
    lead_id       uuid,
    project_id    uuid,
    type          varchar(30) NOT NULL,
    content       text NOT NULL,
    occurred_at   timestamptz NOT NULL,
    meeting_id    uuid,
    owner_id      uuid NOT NULL,
    team_id       uuid,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_activities PRIMARY KEY (id),
    CONSTRAINT uq_activities_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_activities_customer_id ON activities (tenant_id, customer_id, occurred_at DESC);
CREATE INDEX ix_activities_lead_id ON activities (tenant_id, lead_id, occurred_at DESC);
CREATE INDEX ix_activities_project_id ON activities (tenant_id, project_id, occurred_at DESC);
CREATE INDEX ix_activities_meeting_id ON activities (tenant_id, meeting_id);
CREATE INDEX ix_activities_owner_id ON activities (tenant_id, owner_id);
CREATE INDEX ix_activities_team_id ON activities (tenant_id, team_id);
CREATE INDEX ix_activities_created_by_id ON activities (tenant_id, created_by_id);

COMMENT ON TABLE activities IS 'Calls, visits, emails, SMS and notes about a customer.';
COMMENT ON COLUMN activities.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN activities.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN activities.customer_id IS 'Customer the row belongs to.';
COMMENT ON COLUMN activities.lead_id IS 'Lead of the same customer, if the row belongs to one.';
COMMENT ON COLUMN activities.project_id IS 'Project of the same customer, if the row belongs to one. Filled for the rows of a lead when it is won.';
COMMENT ON COLUMN activities.type IS 'Kind of activity. Values: CALL, VISIT, EMAIL, SMS, NOTE.';
COMMENT ON COLUMN activities.content IS 'What happened.';
COMMENT ON COLUMN activities.occurred_at IS 'When it happened (UTC).';
COMMENT ON COLUMN activities.meeting_id IS 'Meeting this is the result of, if any.';
COMMENT ON COLUMN activities.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN activities.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN activities.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN activities.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN activities.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN activities.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN activities.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE tasks (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    customer_id   uuid NOT NULL,
    lead_id       uuid,
    project_id    uuid,
    title         varchar(300) NOT NULL,
    description   text,
    due_at        timestamptz,
    status        varchar(30) NOT NULL,
    completed_at  timestamptz,
    remind_at     timestamptz,
    reminded_at   timestamptz,
    owner_id      uuid NOT NULL,
    team_id       uuid,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_tasks PRIMARY KEY (id),
    CONSTRAINT uq_tasks_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_tasks_owner_id ON tasks (tenant_id, owner_id, status, due_at);
CREATE INDEX ix_tasks_remind_at ON tasks (remind_at) WHERE reminded_at IS NULL;
CREATE INDEX ix_tasks_customer_id ON tasks (tenant_id, customer_id);
CREATE INDEX ix_tasks_lead_id ON tasks (tenant_id, lead_id);
CREATE INDEX ix_tasks_project_id ON tasks (tenant_id, project_id);
CREATE INDEX ix_tasks_team_id ON tasks (tenant_id, team_id);
CREATE INDEX ix_tasks_created_by_id ON tasks (tenant_id, created_by_id);

COMMENT ON TABLE tasks IS 'To-dos with due dates and reminders. The assignee is owner_id; whoever assigned it is created_by_id.';
COMMENT ON COLUMN tasks.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN tasks.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN tasks.customer_id IS 'Customer the row belongs to.';
COMMENT ON COLUMN tasks.lead_id IS 'Lead of the same customer, if the row belongs to one.';
COMMENT ON COLUMN tasks.project_id IS 'Project of the same customer, if the row belongs to one. Filled for the rows of a lead when it is won.';
COMMENT ON COLUMN tasks.title IS 'What is to be done.';
COMMENT ON COLUMN tasks.description IS 'More details.';
COMMENT ON COLUMN tasks.due_at IS 'When it is due (UTC).';
COMMENT ON COLUMN tasks.status IS 'Values: OPEN, DONE.';
COMMENT ON COLUMN tasks.completed_at IS 'When it was done (UTC).';
COMMENT ON COLUMN tasks.remind_at IS 'When to remind the assignee (UTC).';
COMMENT ON COLUMN tasks.reminded_at IS 'When the reminder was sent (UTC), so a retry does not send it twice.';
COMMENT ON COLUMN tasks.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN tasks.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN tasks.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN tasks.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN tasks.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN tasks.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN tasks.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE meetings (
    id                uuid NOT NULL,
    tenant_id         uuid NOT NULL,
    customer_id       uuid NOT NULL,
    lead_id           uuid,
    project_id        uuid,
    type              varchar(30) NOT NULL,
    title             varchar(300) NOT NULL,
    starts_at         timestamptz NOT NULL,
    duration_minutes  integer NOT NULL,
    place             varchar(500),
    attendees         jsonb NOT NULL DEFAULT '[]'::jsonb,
    note              text,
    done_at           timestamptz,
    calendar_event_id varchar(300),
    join_url          varchar(500),
    owner_id          uuid NOT NULL,
    team_id           uuid,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    deleted_at        timestamptz,
    created_by_id     uuid,
    version           integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_meetings PRIMARY KEY (id),
    CONSTRAINT uq_meetings_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_meetings_owner_id ON meetings (tenant_id, owner_id, starts_at);
CREATE INDEX ix_meetings_customer_id ON meetings (tenant_id, customer_id);
CREATE INDEX ix_meetings_lead_id ON meetings (tenant_id, lead_id);
CREATE INDEX ix_meetings_project_id ON meetings (tenant_id, project_id);
CREATE INDEX ix_meetings_team_id ON meetings (tenant_id, team_id);
CREATE INDEX ix_meetings_created_by_id ON meetings (tenant_id, created_by_id);

COMMENT ON TABLE meetings IS 'Site visits, Teams meetings and phone calls with a customer.';
COMMENT ON COLUMN meetings.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN meetings.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN meetings.customer_id IS 'Customer the row belongs to.';
COMMENT ON COLUMN meetings.lead_id IS 'Lead of the same customer, if the row belongs to one.';
COMMENT ON COLUMN meetings.project_id IS 'Project of the same customer, if the row belongs to one. Filled for the rows of a lead when it is won.';
COMMENT ON COLUMN meetings.type IS 'Kind of meeting. Values: SITE, TEAMS, PHONE.';
COMMENT ON COLUMN meetings.title IS 'Subject of the meeting.';
COMMENT ON COLUMN meetings.starts_at IS 'Start (UTC).';
COMMENT ON COLUMN meetings.duration_minutes IS 'Length in minutes.';
COMMENT ON COLUMN meetings.place IS 'Where it takes place.';
COMMENT ON COLUMN meetings.attendees IS 'Email addresses of the invited people.';
COMMENT ON COLUMN meetings.note IS 'Note for the invited people.';
COMMENT ON COLUMN meetings.done_at IS 'When the result was saved as an activity (UTC).';
COMMENT ON COLUMN meetings.calendar_event_id IS 'Event in the owner''s Outlook calendar (phase 2).';
COMMENT ON COLUMN meetings.join_url IS 'Teams link (phase 2).';
COMMENT ON COLUMN meetings.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN meetings.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN meetings.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN meetings.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN meetings.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN meetings.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN meetings.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE attachments (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    customer_id   uuid NOT NULL,
    lead_id       uuid,
    project_id    uuid,
    file_name     varchar(300) NOT NULL,
    content_type  varchar(100) NOT NULL,
    size_bytes    bigint NOT NULL,
    storage_key   varchar(500) NOT NULL,
    thumbnail_key varchar(500),
    owner_id      uuid NOT NULL,
    team_id       uuid,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_attachments PRIMARY KEY (id),
    CONSTRAINT uq_attachments_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_attachments_customer_id ON attachments (tenant_id, customer_id);
CREATE INDEX ix_attachments_lead_id ON attachments (tenant_id, lead_id);
CREATE INDEX ix_attachments_project_id ON attachments (tenant_id, project_id);
CREATE INDEX ix_attachments_owner_id ON attachments (tenant_id, owner_id);
CREATE INDEX ix_attachments_team_id ON attachments (tenant_id, team_id);
CREATE INDEX ix_attachments_created_by_id ON attachments (tenant_id, created_by_id);

COMMENT ON TABLE attachments IS 'Files and photos about a customer. The content is stored outside the database.';
COMMENT ON COLUMN attachments.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN attachments.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN attachments.customer_id IS 'Customer the row belongs to.';
COMMENT ON COLUMN attachments.lead_id IS 'Lead of the same customer, if the row belongs to one.';
COMMENT ON COLUMN attachments.project_id IS 'Project of the same customer, if the row belongs to one. Filled for the rows of a lead when it is won.';
COMMENT ON COLUMN attachments.file_name IS 'Name of the uploaded file.';
COMMENT ON COLUMN attachments.content_type IS 'MIME type.';
COMMENT ON COLUMN attachments.size_bytes IS 'Size of the file.';
COMMENT ON COLUMN attachments.storage_key IS 'Where the file is stored.';
COMMENT ON COLUMN attachments.thumbnail_key IS 'Where the small copy of a photo is stored.';
COMMENT ON COLUMN attachments.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN attachments.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN attachments.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN attachments.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN attachments.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN attachments.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN attachments.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE notifications (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    user_id       uuid NOT NULL,
    type          varchar(30) NOT NULL,
    entity_type   varchar(30),
    entity_id     uuid,
    read_at       timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT uq_notifications_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_notifications_user_id ON notifications (tenant_id, user_id, read_at, created_at DESC);
CREATE INDEX ix_notifications_created_by_id ON notifications (tenant_id, created_by_id);

COMMENT ON TABLE notifications IS 'In-app messages for one user. Only the recipient sees them.';
COMMENT ON COLUMN notifications.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN notifications.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN notifications.user_id IS 'Recipient.';
COMMENT ON COLUMN notifications.type IS 'What happened; the UI builds the text from it. Values: TASK_DUE, RECORD_ASSIGNED, MENTION, QUOTE_ACCEPTED, INVOICE_OVERDUE.';
COMMENT ON COLUMN notifications.entity_type IS 'Type of the record it is about. Values: CUSTOMER, LEAD, PROJECT, TASK, QUOTE.';
COMMENT ON COLUMN notifications.entity_id IS 'Id of the record it is about.';
COMMENT ON COLUMN notifications.read_at IS 'When the recipient read it (UTC).';
COMMENT ON COLUMN notifications.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN notifications.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN notifications.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN notifications.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN notifications.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE privacy_requests (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    type          varchar(30) NOT NULL,
    status        varchar(30) NOT NULL,
    customer_id   uuid,
    received_at   timestamptz NOT NULL,
    due_at        timestamptz NOT NULL,
    completed_at  timestamptz,
    handled_by_id uuid,
    outcome_note  text,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_privacy_requests PRIMARY KEY (id),
    CONSTRAINT uq_privacy_requests_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_privacy_requests_customer_id ON privacy_requests (tenant_id, customer_id);
CREATE INDEX ix_privacy_requests_handled_by_id ON privacy_requests (tenant_id, handled_by_id);
CREATE INDEX ix_privacy_requests_created_by_id ON privacy_requests (tenant_id, created_by_id);

COMMENT ON TABLE privacy_requests IS 'Requests to see, correct or purge personal information (Privacy Act 2020).';
COMMENT ON COLUMN privacy_requests.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN privacy_requests.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN privacy_requests.type IS 'Values: ACCESS, CORRECTION, PURGE.';
COMMENT ON COLUMN privacy_requests.status IS 'Values: OPEN, COMPLETED, DECLINED.';
COMMENT ON COLUMN privacy_requests.customer_id IS 'The person. Cleared when the customer is purged.';
COMMENT ON COLUMN privacy_requests.received_at IS 'When the request came in (UTC).';
COMMENT ON COLUMN privacy_requests.due_at IS 'Response deadline (UTC).';
COMMENT ON COLUMN privacy_requests.completed_at IS 'When it was completed (UTC).';
COMMENT ON COLUMN privacy_requests.handled_by_id IS 'Member who handled it.';
COMMENT ON COLUMN privacy_requests.outcome_note IS 'What was done. No personal information.';
COMMENT ON COLUMN privacy_requests.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN privacy_requests.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN privacy_requests.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN privacy_requests.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN privacy_requests.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE import_jobs (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    entity_type   varchar(30) NOT NULL,
    status        varchar(30) NOT NULL,
    file_name     varchar(300) NOT NULL,
    total_rows    integer NOT NULL DEFAULT 0,
    imported_rows integer NOT NULL DEFAULT 0,
    failed_rows   integer NOT NULL DEFAULT 0,
    errors        jsonb,
    completed_at  timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_import_jobs PRIMARY KEY (id),
    CONSTRAINT uq_import_jobs_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_import_jobs_created_by_id ON import_jobs (tenant_id, created_by_id);

COMMENT ON TABLE import_jobs IS 'CSV imports and their results.';
COMMENT ON COLUMN import_jobs.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN import_jobs.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN import_jobs.entity_type IS 'Kind of record that is imported. Values: CUSTOMER, LEAD.';
COMMENT ON COLUMN import_jobs.status IS 'Progress of the import. Values: PENDING, RUNNING, COMPLETED, FAILED.';
COMMENT ON COLUMN import_jobs.file_name IS 'Name of the uploaded file.';
COMMENT ON COLUMN import_jobs.total_rows IS 'Number of rows in the file.';
COMMENT ON COLUMN import_jobs.imported_rows IS 'Number of rows imported.';
COMMENT ON COLUMN import_jobs.failed_rows IS 'Number of rows rejected.';
COMMENT ON COLUMN import_jobs.errors IS 'Row number, column and error code of each problem. Never cell values.';
COMMENT ON COLUMN import_jobs.completed_at IS 'When the import finished (UTC).';
COMMENT ON COLUMN import_jobs.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN import_jobs.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN import_jobs.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN import_jobs.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN import_jobs.version IS 'Increased on every change, to detect simultaneous edits.';

-- Foreign keys come last, because some tables refer to each other
ALTER TABLE user_logins ADD CONSTRAINT fk_user_logins_user_id FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT;
ALTER TABLE user_tokens ADD CONSTRAINT fk_user_tokens_user_id FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT;
ALTER TABLE audit_logs ADD CONSTRAINT fk_audit_logs_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE audit_logs ADD CONSTRAINT fk_audit_logs_user_id FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT;
ALTER TABLE tenant_settings ADD CONSTRAINT fk_tenant_settings_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE tenant_settings ADD CONSTRAINT fk_tenant_settings_new_customer_stage_id FOREIGN KEY (tenant_id, new_customer_stage_id) REFERENCES lifecycle_stages (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tenant_settings ADD CONSTRAINT fk_tenant_settings_won_customer_stage_id FOREIGN KEY (tenant_id, won_customer_stage_id) REFERENCES lifecycle_stages (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tenant_settings ADD CONSTRAINT fk_tenant_settings_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE roles ADD CONSTRAINT fk_roles_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE roles ADD CONSTRAINT fk_roles_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE tenant_memberships ADD CONSTRAINT fk_tenant_memberships_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE tenant_memberships ADD CONSTRAINT fk_tenant_memberships_user_id FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT;
ALTER TABLE tenant_memberships ADD CONSTRAINT fk_tenant_memberships_role_id FOREIGN KEY (tenant_id, role_id) REFERENCES roles (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tenant_memberships ADD CONSTRAINT fk_tenant_memberships_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tenant_memberships ADD CONSTRAINT fk_tenant_memberships_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE teams ADD CONSTRAINT fk_teams_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE teams ADD CONSTRAINT fk_teams_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE user_invitations ADD CONSTRAINT fk_user_invitations_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE user_invitations ADD CONSTRAINT fk_user_invitations_role_id FOREIGN KEY (tenant_id, role_id) REFERENCES roles (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE user_invitations ADD CONSTRAINT fk_user_invitations_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE user_invitations ADD CONSTRAINT fk_user_invitations_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE lifecycle_stages ADD CONSTRAINT fk_lifecycle_stages_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE lifecycle_stages ADD CONSTRAINT fk_lifecycle_stages_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE lead_sources ADD CONSTRAINT fk_lead_sources_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE lead_sources ADD CONSTRAINT fk_lead_sources_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE enquiry_types ADD CONSTRAINT fk_enquiry_types_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE enquiry_types ADD CONSTRAINT fk_enquiry_types_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE services ADD CONSTRAINT fk_services_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE services ADD CONSTRAINT fk_services_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE quote_packages ADD CONSTRAINT fk_quote_packages_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE quote_packages ADD CONSTRAINT fk_quote_packages_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE quote_package_lines ADD CONSTRAINT fk_quote_package_lines_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE quote_package_lines ADD CONSTRAINT fk_quote_package_lines_package_id FOREIGN KEY (tenant_id, package_id) REFERENCES quote_packages (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE quote_package_lines ADD CONSTRAINT fk_quote_package_lines_service_id FOREIGN KEY (tenant_id, service_id) REFERENCES services (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE quote_package_lines ADD CONSTRAINT fk_quote_package_lines_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE customers ADD CONSTRAINT fk_customers_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE customers ADD CONSTRAINT fk_customers_stage_id FOREIGN KEY (tenant_id, stage_id) REFERENCES lifecycle_stages (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE customers ADD CONSTRAINT fk_customers_enquiry_type_id FOREIGN KEY (tenant_id, enquiry_type_id) REFERENCES enquiry_types (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE customers ADD CONSTRAINT fk_customers_source_id FOREIGN KEY (tenant_id, source_id) REFERENCES lead_sources (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE customers ADD CONSTRAINT fk_customers_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE customers ADD CONSTRAINT fk_customers_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE customers ADD CONSTRAINT fk_customers_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_customer_id FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_stage_id FOREIGN KEY (tenant_id, stage_id) REFERENCES lifecycle_stages (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_enquiry_type_id FOREIGN KEY (tenant_id, enquiry_type_id) REFERENCES enquiry_types (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_source_id FOREIGN KEY (tenant_id, source_id) REFERENCES lead_sources (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE lead_stage_history ADD CONSTRAINT fk_lead_stage_history_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE lead_stage_history ADD CONSTRAINT fk_lead_stage_history_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE lead_stage_history ADD CONSTRAINT fk_lead_stage_history_from_stage_id FOREIGN KEY (tenant_id, from_stage_id) REFERENCES lifecycle_stages (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE lead_stage_history ADD CONSTRAINT fk_lead_stage_history_to_stage_id FOREIGN KEY (tenant_id, to_stage_id) REFERENCES lifecycle_stages (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE lead_stage_history ADD CONSTRAINT fk_lead_stage_history_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE projects ADD CONSTRAINT fk_projects_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE projects ADD CONSTRAINT fk_projects_customer_id FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE projects ADD CONSTRAINT fk_projects_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE projects ADD CONSTRAINT fk_projects_stage_id FOREIGN KEY (tenant_id, stage_id) REFERENCES lifecycle_stages (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE projects ADD CONSTRAINT fk_projects_enquiry_type_id FOREIGN KEY (tenant_id, enquiry_type_id) REFERENCES enquiry_types (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE projects ADD CONSTRAINT fk_projects_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE projects ADD CONSTRAINT fk_projects_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE projects ADD CONSTRAINT fk_projects_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE quotes ADD CONSTRAINT fk_quotes_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE quotes ADD CONSTRAINT fk_quotes_customer_id FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE quotes ADD CONSTRAINT fk_quotes_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE quotes ADD CONSTRAINT fk_quotes_project_id FOREIGN KEY (tenant_id, project_id) REFERENCES projects (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE quotes ADD CONSTRAINT fk_quotes_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE quotes ADD CONSTRAINT fk_quotes_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE quotes ADD CONSTRAINT fk_quotes_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE quote_lines ADD CONSTRAINT fk_quote_lines_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE quote_lines ADD CONSTRAINT fk_quote_lines_quote_id FOREIGN KEY (tenant_id, quote_id) REFERENCES quotes (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE quote_lines ADD CONSTRAINT fk_quote_lines_service_id FOREIGN KEY (tenant_id, service_id) REFERENCES services (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE quote_lines ADD CONSTRAINT fk_quote_lines_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_customer_id FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_project_id FOREIGN KEY (tenant_id, project_id) REFERENCES projects (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_meeting_id FOREIGN KEY (tenant_id, meeting_id) REFERENCES meetings (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_customer_id FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_project_id FOREIGN KEY (tenant_id, project_id) REFERENCES projects (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE meetings ADD CONSTRAINT fk_meetings_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE meetings ADD CONSTRAINT fk_meetings_customer_id FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE meetings ADD CONSTRAINT fk_meetings_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE meetings ADD CONSTRAINT fk_meetings_project_id FOREIGN KEY (tenant_id, project_id) REFERENCES projects (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE meetings ADD CONSTRAINT fk_meetings_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE meetings ADD CONSTRAINT fk_meetings_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE meetings ADD CONSTRAINT fk_meetings_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE attachments ADD CONSTRAINT fk_attachments_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE attachments ADD CONSTRAINT fk_attachments_customer_id FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE attachments ADD CONSTRAINT fk_attachments_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE attachments ADD CONSTRAINT fk_attachments_project_id FOREIGN KEY (tenant_id, project_id) REFERENCES projects (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE attachments ADD CONSTRAINT fk_attachments_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE attachments ADD CONSTRAINT fk_attachments_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE attachments ADD CONSTRAINT fk_attachments_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE notifications ADD CONSTRAINT fk_notifications_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE notifications ADD CONSTRAINT fk_notifications_user_id FOREIGN KEY (tenant_id, user_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE notifications ADD CONSTRAINT fk_notifications_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE privacy_requests ADD CONSTRAINT fk_privacy_requests_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE privacy_requests ADD CONSTRAINT fk_privacy_requests_customer_id FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE privacy_requests ADD CONSTRAINT fk_privacy_requests_handled_by_id FOREIGN KEY (tenant_id, handled_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE privacy_requests ADD CONSTRAINT fk_privacy_requests_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE import_jobs ADD CONSTRAINT fk_import_jobs_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE import_jobs ADD CONSTRAINT fk_import_jobs_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
