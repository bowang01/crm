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
COMMENT ON COLUMN audit_logs.action IS 'What was done. LOGIN is written when a user enters a tenant. Values: LOGIN, EXPORT, DELETE, PERMISSION_CHANGE, PURGE, STAGE_CORRECTION.';
COMMENT ON COLUMN audit_logs.entity_type IS 'Type of the affected record, if any. Values: TENANT, TENANT_MEMBERSHIP, TEAM, LEAD, ACCOUNT, CONTACT, OPPORTUNITY, ACTIVITY, TASK.';
COMMENT ON COLUMN audit_logs.entity_id IS 'Id of the affected record. No foreign key, so the entry survives a purge.';
COMMENT ON COLUMN audit_logs.details IS 'Names of the changed fields. Never personal values.';
COMMENT ON COLUMN audit_logs.ip_address IS 'IP address of the request. Stored for sign-ins; null for other actions.';
COMMENT ON COLUMN audit_logs.occurred_at IS 'When it happened (UTC).';

CREATE TABLE tenant_memberships (
    id               uuid NOT NULL,
    tenant_id        uuid NOT NULL,
    user_id          uuid NOT NULL,
    team_id          uuid,
    role             varchar(30) NOT NULL,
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
CREATE INDEX ix_tenant_memberships_team_id ON tenant_memberships (tenant_id, team_id);
CREATE INDEX ix_tenant_memberships_created_by_id ON tenant_memberships (tenant_id, created_by_id);

COMMENT ON TABLE tenant_memberships IS 'Which users belong to which tenant, with their role and team there.';
COMMENT ON COLUMN tenant_memberships.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN tenant_memberships.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN tenant_memberships.user_id IS 'The member. Unique per tenant, also when deleted.';
COMMENT ON COLUMN tenant_memberships.team_id IS 'The member''s team in this tenant. Null when in no team.';
COMMENT ON COLUMN tenant_memberships.role IS 'SALES_REP sees own records, MANAGER the team''s, ADMIN all. Values: SALES_REP, MANAGER, ADMIN.';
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

CREATE INDEX ix_teams_created_by_id ON teams (tenant_id, created_by_id);
CREATE UNIQUE INDEX ux_teams_name ON teams (tenant_id, name) WHERE deleted_at IS NULL;

COMMENT ON TABLE teams IS 'Teams of a tenant. A manager sees the records of their team.';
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
    role          varchar(30) NOT NULL,
    team_id       uuid,
    token_hash    varchar(128) NOT NULL,
    expires_at    timestamptz NOT NULL,
    accepted_at   timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_user_invitations PRIMARY KEY (id),
    CONSTRAINT uq_user_invitations_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_user_invitations_team_id ON user_invitations (tenant_id, team_id);
CREATE INDEX ix_user_invitations_created_by_id ON user_invitations (tenant_id, created_by_id);
-- Unique across tenants: the token is looked up before a tenant is known
CREATE UNIQUE INDEX ux_user_invitations_token_hash ON user_invitations (token_hash);

COMMENT ON TABLE user_invitations IS 'Invitations to join a tenant.';
COMMENT ON COLUMN user_invitations.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN user_invitations.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN user_invitations.email IS 'Email address the invitation was sent to.';
COMMENT ON COLUMN user_invitations.role IS 'Role the person gets. Values: SALES_REP, MANAGER, ADMIN.';
COMMENT ON COLUMN user_invitations.team_id IS 'Team the person joins. Null for no team.';
COMMENT ON COLUMN user_invitations.token_hash IS 'Hash of the token in the emailed link. The token itself is never stored.';
COMMENT ON COLUMN user_invitations.expires_at IS 'The invitation is valid until this time (UTC).';
COMMENT ON COLUMN user_invitations.accepted_at IS 'When it was accepted (UTC). Null while open.';
COMMENT ON COLUMN user_invitations.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN user_invitations.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN user_invitations.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN user_invitations.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN user_invitations.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE leads (
    id                       uuid NOT NULL,
    tenant_id                uuid NOT NULL,
    name                     varchar(200) NOT NULL,
    company_name             varchar(200),
    title                    varchar(100),
    phone                    varchar(30),
    email                    varchar(256),
    status                   varchar(30) NOT NULL,
    source                   varchar(30) NOT NULL,
    source_detail            varchar(300),
    privacy_notice_status    varchar(30) NOT NULL,
    privacy_notified_at      timestamptz,
    remark                   text,
    disqualified_reason      varchar(500),
    converted_at             timestamptz,
    converted_account_id     uuid,
    converted_contact_id     uuid,
    converted_opportunity_id uuid,
    owner_id                 uuid NOT NULL,
    team_id                  uuid,
    created_at               timestamptz NOT NULL DEFAULT now(),
    updated_at               timestamptz NOT NULL DEFAULT now(),
    deleted_at               timestamptz,
    created_by_id            uuid,
    version                  integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_leads PRIMARY KEY (id),
    CONSTRAINT uq_leads_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_leads_status ON leads (tenant_id, status);
CREATE INDEX ix_leads_created_at ON leads (tenant_id, created_at);
CREATE INDEX ix_leads_email ON leads (tenant_id, lower(email));
CREATE INDEX ix_leads_converted_account_id ON leads (tenant_id, converted_account_id);
CREATE INDEX ix_leads_converted_contact_id ON leads (tenant_id, converted_contact_id);
CREATE INDEX ix_leads_converted_opportunity_id ON leads (tenant_id, converted_opportunity_id);
CREATE INDEX ix_leads_owner_id ON leads (tenant_id, owner_id);
CREATE INDEX ix_leads_team_id ON leads (tenant_id, team_id);
CREATE INDEX ix_leads_created_by_id ON leads (tenant_id, created_by_id);

COMMENT ON TABLE leads IS 'People or businesses that may become customers, not yet qualified.';
COMMENT ON COLUMN leads.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN leads.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN leads.name IS 'Name of the person.';
COMMENT ON COLUMN leads.company_name IS 'Company name. Null for an individual.';
COMMENT ON COLUMN leads.title IS 'Job title.';
COMMENT ON COLUMN leads.phone IS 'Phone number.';
COMMENT ON COLUMN leads.email IS 'Email address. Not unique.';
COMMENT ON COLUMN leads.status IS 'CONVERTED and DISQUALIFIED are final. Values: NEW, CONTACTED, CONVERTED, DISQUALIFIED.';
COMMENT ON COLUMN leads.source IS 'Where the personal data came from (Privacy Act 2020). Values: DIRECT, WEBSITE, REFERRAL, EVENT, ADVERTISING, PUBLIC_REGISTER, PURCHASED_LIST, IMPORT, OTHER.';
COMMENT ON COLUMN leads.source_detail IS 'More about the source, e.g. the name of the event or list.';
COMMENT ON COLUMN leads.privacy_notice_status IS 'Whether the person was told that a third party supplied their data (IPP3A). Values: NOT_REQUIRED, PENDING, NOTIFIED.';
COMMENT ON COLUMN leads.privacy_notified_at IS 'When the person was told (UTC).';
COMMENT ON COLUMN leads.remark IS 'Free-text notes.';
COMMENT ON COLUMN leads.disqualified_reason IS 'Why the lead was disqualified.';
COMMENT ON COLUMN leads.converted_at IS 'When the lead was converted (UTC).';
COMMENT ON COLUMN leads.converted_account_id IS 'Account created or chosen at conversion.';
COMMENT ON COLUMN leads.converted_contact_id IS 'Contact created or chosen at conversion.';
COMMENT ON COLUMN leads.converted_opportunity_id IS 'Opportunity created at conversion, if any.';
COMMENT ON COLUMN leads.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN leads.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN leads.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN leads.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN leads.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN leads.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN leads.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE accounts (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    type          varchar(30) NOT NULL,
    name          varchar(200) NOT NULL,
    nzbn          varchar(13),
    industry      varchar(100),
    size          varchar(30),
    source        varchar(30),
    status        varchar(30) NOT NULL,
    phone         varchar(30),
    website       varchar(300),
    address_line1 varchar(200),
    address_line2 varchar(200),
    suburb        varchar(100),
    city          varchar(100),
    postcode      varchar(10),
    country_code  varchar(2) NOT NULL DEFAULT 'NZ',
    remark        text,
    owner_id      uuid NOT NULL,
    team_id       uuid,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_accounts PRIMARY KEY (id),
    CONSTRAINT uq_accounts_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_accounts_name ON accounts (tenant_id, name);
CREATE INDEX ix_accounts_owner_id ON accounts (tenant_id, owner_id);
CREATE INDEX ix_accounts_team_id ON accounts (tenant_id, team_id);
CREATE INDEX ix_accounts_created_by_id ON accounts (tenant_id, created_by_id);

COMMENT ON TABLE accounts IS 'Customers: companies or individuals.';
COMMENT ON COLUMN accounts.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN accounts.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN accounts.type IS 'An INDIVIDUAL has exactly one contact, which holds the personal details. Values: COMPANY, INDIVIDUAL.';
COMMENT ON COLUMN accounts.name IS 'Company name, or the person''s name.';
COMMENT ON COLUMN accounts.nzbn IS 'New Zealand Business Number, 13 digits. Companies only.';
COMMENT ON COLUMN accounts.industry IS 'Industry, free text.';
COMMENT ON COLUMN accounts.size IS 'Number of employees, e.g. 20-49. Companies only.';
COMMENT ON COLUMN accounts.source IS 'Where the customer came from. Values: DIRECT, WEBSITE, REFERRAL, EVENT, ADVERTISING, PUBLIC_REGISTER, PURCHASED_LIST, IMPORT, OTHER.';
COMMENT ON COLUMN accounts.status IS 'Stage of the customer relationship. Values: PROSPECT, CUSTOMER, INACTIVE.';
COMMENT ON COLUMN accounts.phone IS 'Main phone number of the company. A person''s number is on the contact.';
COMMENT ON COLUMN accounts.website IS 'Website address, http or https.';
COMMENT ON COLUMN accounts.address_line1 IS 'Street address.';
COMMENT ON COLUMN accounts.address_line2 IS 'Second address line, e.g. unit or building.';
COMMENT ON COLUMN accounts.suburb IS 'Suburb.';
COMMENT ON COLUMN accounts.city IS 'City or town.';
COMMENT ON COLUMN accounts.postcode IS 'Postcode.';
COMMENT ON COLUMN accounts.country_code IS 'ISO 3166-1 alpha-2 country code.';
COMMENT ON COLUMN accounts.remark IS 'Free-text notes.';
COMMENT ON COLUMN accounts.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN accounts.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN accounts.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN accounts.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN accounts.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN accounts.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN accounts.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE contacts (
    id                    uuid NOT NULL,
    tenant_id             uuid NOT NULL,
    account_id            uuid NOT NULL,
    name                  varchar(200) NOT NULL,
    title                 varchar(100),
    phone                 varchar(30),
    email                 varchar(256),
    is_primary            boolean NOT NULL DEFAULT false,
    source                varchar(30) NOT NULL,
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
    CONSTRAINT pk_contacts PRIMARY KEY (id),
    CONSTRAINT uq_contacts_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_contacts_name ON contacts (tenant_id, name);
CREATE INDEX ix_contacts_account_id ON contacts (tenant_id, account_id);
CREATE INDEX ix_contacts_owner_id ON contacts (tenant_id, owner_id);
CREATE INDEX ix_contacts_team_id ON contacts (tenant_id, team_id);
CREATE INDEX ix_contacts_created_by_id ON contacts (tenant_id, created_by_id);
CREATE UNIQUE INDEX ux_contacts_email ON contacts (tenant_id, lower(email)) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX ux_contacts_primary ON contacts (tenant_id, account_id) WHERE is_primary AND deleted_at IS NULL;

COMMENT ON TABLE contacts IS 'People at an account.';
COMMENT ON COLUMN contacts.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN contacts.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN contacts.account_id IS 'Account the person belongs to.';
COMMENT ON COLUMN contacts.name IS 'Name of the person.';
COMMENT ON COLUMN contacts.title IS 'Job title.';
COMMENT ON COLUMN contacts.phone IS 'Phone number.';
COMMENT ON COLUMN contacts.email IS 'Email address. Unique per tenant, ignoring upper and lower case, among rows that are not deleted.';
COMMENT ON COLUMN contacts.is_primary IS 'The main person to talk to. At most one per account.';
COMMENT ON COLUMN contacts.source IS 'Where the personal data came from (Privacy Act 2020). Values: DIRECT, WEBSITE, REFERRAL, EVENT, ADVERTISING, PUBLIC_REGISTER, PURCHASED_LIST, IMPORT, OTHER.';
COMMENT ON COLUMN contacts.source_detail IS 'More about the source, e.g. the name of the event or list.';
COMMENT ON COLUMN contacts.privacy_notice_status IS 'Whether the person was told that a third party supplied their data (IPP3A). Values: NOT_REQUIRED, PENDING, NOTIFIED.';
COMMENT ON COLUMN contacts.privacy_notified_at IS 'When the person was told (UTC).';
COMMENT ON COLUMN contacts.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN contacts.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN contacts.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN contacts.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN contacts.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN contacts.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN contacts.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE opportunities (
    id                  uuid NOT NULL,
    tenant_id           uuid NOT NULL,
    account_id          uuid NOT NULL,
    name                varchar(200) NOT NULL,
    amount              numeric(18,2) NOT NULL DEFAULT 0,
    currency            varchar(3) NOT NULL,
    stage               varchar(30) NOT NULL,
    expected_close_date date,
    closed_at           timestamptz,
    lost_reason         varchar(500),
    owner_id            uuid NOT NULL,
    team_id             uuid,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    deleted_at          timestamptz,
    created_by_id       uuid,
    version             integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_opportunities PRIMARY KEY (id),
    CONSTRAINT uq_opportunities_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_opportunities_stage ON opportunities (tenant_id, stage);
CREATE INDEX ix_opportunities_account_id ON opportunities (tenant_id, account_id);
CREATE INDEX ix_opportunities_closed_at ON opportunities (tenant_id, closed_at);
CREATE INDEX ix_opportunities_owner_id ON opportunities (tenant_id, owner_id);
CREATE INDEX ix_opportunities_team_id ON opportunities (tenant_id, team_id);
CREATE INDEX ix_opportunities_created_by_id ON opportunities (tenant_id, created_by_id);

COMMENT ON TABLE opportunities IS 'Possible sales to an account.';
COMMENT ON COLUMN opportunities.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN opportunities.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN opportunities.account_id IS 'Account the sale is for.';
COMMENT ON COLUMN opportunities.name IS 'Short description of the sale.';
COMMENT ON COLUMN opportunities.amount IS 'Expected value, excluding GST. Fixed once WON or LOST.';
COMMENT ON COLUMN opportunities.currency IS 'ISO 4217 code. Always the tenant''s currency for now.';
COMMENT ON COLUMN opportunities.stage IS 'Moves forward in order. Any open stage can move straight to LOST. Values: QUALIFIED, PROPOSAL, NEGOTIATION, WON, LOST.';
COMMENT ON COLUMN opportunities.expected_close_date IS 'Date the sale is expected to close.';
COMMENT ON COLUMN opportunities.closed_at IS 'When it was won or lost (UTC).';
COMMENT ON COLUMN opportunities.lost_reason IS 'Why it was lost. Required when LOST.';
COMMENT ON COLUMN opportunities.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN opportunities.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN opportunities.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN opportunities.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN opportunities.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN opportunities.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN opportunities.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE opportunity_stage_history (
    id             uuid NOT NULL,
    tenant_id      uuid NOT NULL,
    opportunity_id uuid NOT NULL,
    from_stage     varchar(30),
    to_stage       varchar(30) NOT NULL,
    amount         numeric(18,2) NOT NULL,
    changed_at     timestamptz NOT NULL,
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    deleted_at     timestamptz,
    created_by_id  uuid,
    version        integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_opportunity_stage_history PRIMARY KEY (id),
    CONSTRAINT uq_opportunity_stage_history_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_opportunity_stage_history_opportunity_id_changed_at ON opportunity_stage_history (tenant_id, opportunity_id, changed_at);
CREATE INDEX ix_opportunity_stage_history_created_by_id ON opportunity_stage_history (tenant_id, created_by_id);

COMMENT ON TABLE opportunity_stage_history IS 'Every stage change of an opportunity.';
COMMENT ON COLUMN opportunity_stage_history.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN opportunity_stage_history.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN opportunity_stage_history.opportunity_id IS 'Opportunity that changed.';
COMMENT ON COLUMN opportunity_stage_history.from_stage IS 'Stage before the change. Null when the opportunity was created. Values: QUALIFIED, PROPOSAL, NEGOTIATION, WON, LOST.';
COMMENT ON COLUMN opportunity_stage_history.to_stage IS 'Stage after the change. Values: QUALIFIED, PROPOSAL, NEGOTIATION, WON, LOST.';
COMMENT ON COLUMN opportunity_stage_history.amount IS 'Amount at that moment, excluding GST.';
COMMENT ON COLUMN opportunity_stage_history.changed_at IS 'When the stage changed (UTC).';
COMMENT ON COLUMN opportunity_stage_history.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN opportunity_stage_history.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN opportunity_stage_history.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN opportunity_stage_history.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN opportunity_stage_history.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE activities (
    id             uuid NOT NULL,
    tenant_id      uuid NOT NULL,
    type           varchar(30) NOT NULL,
    content        text NOT NULL,
    occurred_at    timestamptz NOT NULL,
    lead_id        uuid,
    account_id     uuid,
    contact_id     uuid,
    opportunity_id uuid,
    owner_id       uuid NOT NULL,
    team_id        uuid,
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    deleted_at     timestamptz,
    created_by_id  uuid,
    version        integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_activities PRIMARY KEY (id),
    CONSTRAINT uq_activities_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_activities_has_link CHECK (num_nonnulls(lead_id, account_id, contact_id, opportunity_id) >= 1)
);

CREATE INDEX ix_activities_lead_id_occurred_at ON activities (tenant_id, lead_id, occurred_at DESC);
CREATE INDEX ix_activities_account_id_occurred_at ON activities (tenant_id, account_id, occurred_at DESC);
CREATE INDEX ix_activities_contact_id_occurred_at ON activities (tenant_id, contact_id, occurred_at DESC);
CREATE INDEX ix_activities_opportunity_id_occurred_at ON activities (tenant_id, opportunity_id, occurred_at DESC);
CREATE INDEX ix_activities_owner_id ON activities (tenant_id, owner_id);
CREATE INDEX ix_activities_team_id ON activities (tenant_id, team_id);
CREATE INDEX ix_activities_created_by_id ON activities (tenant_id, created_by_id);

COMMENT ON TABLE activities IS 'Calls, visits, emails and notes. Linked to at least one record.';
COMMENT ON COLUMN activities.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN activities.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN activities.type IS 'Kind of activity. Values: CALL, VISIT, EMAIL, NOTE.';
COMMENT ON COLUMN activities.content IS 'What happened or was said.';
COMMENT ON COLUMN activities.occurred_at IS 'When it took place (UTC).';
COMMENT ON COLUMN activities.lead_id IS 'Linked lead, if any.';
COMMENT ON COLUMN activities.account_id IS 'Linked account. Filled from the contact or opportunity when one is linked.';
COMMENT ON COLUMN activities.contact_id IS 'Linked contact, if any.';
COMMENT ON COLUMN activities.opportunity_id IS 'Linked opportunity, if any.';
COMMENT ON COLUMN activities.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN activities.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN activities.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN activities.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN activities.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN activities.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN activities.version IS 'Increased on every change, to detect simultaneous edits.';

CREATE TABLE tasks (
    id             uuid NOT NULL,
    tenant_id      uuid NOT NULL,
    title          varchar(300) NOT NULL,
    description    text,
    due_at         timestamptz,
    status         varchar(30) NOT NULL,
    completed_at   timestamptz,
    remind_at      timestamptz,
    reminded_at    timestamptz,
    lead_id        uuid,
    account_id     uuid,
    contact_id     uuid,
    opportunity_id uuid,
    owner_id       uuid NOT NULL,
    team_id        uuid,
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    deleted_at     timestamptz,
    created_by_id  uuid,
    version        integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_tasks PRIMARY KEY (id),
    CONSTRAINT uq_tasks_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_tasks_owner_id_status_due_at ON tasks (tenant_id, owner_id, status, due_at);
CREATE INDEX ix_tasks_lead_id ON tasks (tenant_id, lead_id);
CREATE INDEX ix_tasks_account_id ON tasks (tenant_id, account_id);
CREATE INDEX ix_tasks_contact_id ON tasks (tenant_id, contact_id);
CREATE INDEX ix_tasks_opportunity_id ON tasks (tenant_id, opportunity_id);
CREATE INDEX ix_tasks_team_id ON tasks (tenant_id, team_id);
CREATE INDEX ix_tasks_created_by_id ON tasks (tenant_id, created_by_id);
CREATE INDEX ix_tasks_remind_at ON tasks (remind_at) WHERE reminded_at IS NULL;

COMMENT ON TABLE tasks IS 'To-dos. The assignee is owner_id.';
COMMENT ON COLUMN tasks.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN tasks.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN tasks.title IS 'What to do.';
COMMENT ON COLUMN tasks.description IS 'More details.';
COMMENT ON COLUMN tasks.due_at IS 'When it is due (UTC).';
COMMENT ON COLUMN tasks.status IS 'Progress of the task. Values: OPEN, DONE, CANCELLED.';
COMMENT ON COLUMN tasks.completed_at IS 'When it was done (UTC).';
COMMENT ON COLUMN tasks.remind_at IS 'When to remind the assignee (UTC).';
COMMENT ON COLUMN tasks.reminded_at IS 'When the reminder was sent (UTC). Prevents sending it twice.';
COMMENT ON COLUMN tasks.lead_id IS 'Linked lead, if any.';
COMMENT ON COLUMN tasks.account_id IS 'Linked account, if any.';
COMMENT ON COLUMN tasks.contact_id IS 'Linked contact, if any.';
COMMENT ON COLUMN tasks.opportunity_id IS 'Linked opportunity, if any.';
COMMENT ON COLUMN tasks.owner_id IS 'Responsible user. Decides who can see the row: own, team or all.';
COMMENT ON COLUMN tasks.team_id IS 'The owner''s team. Null when the owner has no team.';
COMMENT ON COLUMN tasks.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN tasks.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN tasks.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN tasks.created_by_id IS 'User who created the row. Null when a background job created it.';
COMMENT ON COLUMN tasks.version IS 'Increased on every change, to detect simultaneous edits.';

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

CREATE INDEX ix_notifications_user_id_read_at_created_at ON notifications (tenant_id, user_id, read_at, created_at DESC);
CREATE INDEX ix_notifications_created_by_id ON notifications (tenant_id, created_by_id);

COMMENT ON TABLE notifications IS 'Messages shown to one user inside the CRM.';
COMMENT ON COLUMN notifications.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN notifications.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN notifications.user_id IS 'Recipient. Nobody else can see it.';
COMMENT ON COLUMN notifications.type IS 'What the message is about. The UI builds the text from it. Values: TASK_DUE, RECORD_ASSIGNED.';
COMMENT ON COLUMN notifications.entity_type IS 'Type of the related record, if any. Values: TENANT, TENANT_MEMBERSHIP, TEAM, LEAD, ACCOUNT, CONTACT, OPPORTUNITY, ACTIVITY, TASK.';
COMMENT ON COLUMN notifications.entity_id IS 'Id of the related record, if any.';
COMMENT ON COLUMN notifications.read_at IS 'When the user read it (UTC). Null while unread.';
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
    contact_id    uuid,
    lead_id       uuid,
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

CREATE INDEX ix_privacy_requests_contact_id ON privacy_requests (tenant_id, contact_id);
CREATE INDEX ix_privacy_requests_lead_id ON privacy_requests (tenant_id, lead_id);
CREATE INDEX ix_privacy_requests_handled_by_id ON privacy_requests (tenant_id, handled_by_id);
CREATE INDEX ix_privacy_requests_created_by_id ON privacy_requests (tenant_id, created_by_id);

COMMENT ON TABLE privacy_requests IS 'Requests of people to see, correct or erase their data (Privacy Act 2020).';
COMMENT ON COLUMN privacy_requests.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN privacy_requests.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN privacy_requests.type IS 'What the person asked for. Values: ACCESS, CORRECTION, PURGE.';
COMMENT ON COLUMN privacy_requests.status IS 'Progress of the request. Values: OPEN, COMPLETED, DECLINED.';
COMMENT ON COLUMN privacy_requests.contact_id IS 'Contact the request is about. Cleared when the contact is purged.';
COMMENT ON COLUMN privacy_requests.lead_id IS 'Lead the request is about. Cleared when the lead is purged.';
COMMENT ON COLUMN privacy_requests.received_at IS 'When the request arrived (UTC).';
COMMENT ON COLUMN privacy_requests.due_at IS 'Deadline for the response (UTC).';
COMMENT ON COLUMN privacy_requests.completed_at IS 'When it was finished (UTC).';
COMMENT ON COLUMN privacy_requests.handled_by_id IS 'Member who handled it.';
COMMENT ON COLUMN privacy_requests.outcome_note IS 'Result. Must not contain personal information.';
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
COMMENT ON COLUMN import_jobs.entity_type IS 'Kind of record that is imported. Values: LEAD, ACCOUNT, CONTACT.';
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
ALTER TABLE tenant_memberships ADD CONSTRAINT fk_tenant_memberships_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE tenant_memberships ADD CONSTRAINT fk_tenant_memberships_user_id FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT;
ALTER TABLE tenant_memberships ADD CONSTRAINT fk_tenant_memberships_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tenant_memberships ADD CONSTRAINT fk_tenant_memberships_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE teams ADD CONSTRAINT fk_teams_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE teams ADD CONSTRAINT fk_teams_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE user_invitations ADD CONSTRAINT fk_user_invitations_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE user_invitations ADD CONSTRAINT fk_user_invitations_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE user_invitations ADD CONSTRAINT fk_user_invitations_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_converted_account_id FOREIGN KEY (tenant_id, converted_account_id) REFERENCES accounts (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_converted_contact_id FOREIGN KEY (tenant_id, converted_contact_id) REFERENCES contacts (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_converted_opportunity_id FOREIGN KEY (tenant_id, converted_opportunity_id) REFERENCES opportunities (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE leads ADD CONSTRAINT fk_leads_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE accounts ADD CONSTRAINT fk_accounts_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE accounts ADD CONSTRAINT fk_accounts_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE accounts ADD CONSTRAINT fk_accounts_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE accounts ADD CONSTRAINT fk_accounts_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE contacts ADD CONSTRAINT fk_contacts_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE contacts ADD CONSTRAINT fk_contacts_account_id FOREIGN KEY (tenant_id, account_id) REFERENCES accounts (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE contacts ADD CONSTRAINT fk_contacts_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE contacts ADD CONSTRAINT fk_contacts_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE contacts ADD CONSTRAINT fk_contacts_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE opportunities ADD CONSTRAINT fk_opportunities_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE opportunities ADD CONSTRAINT fk_opportunities_account_id FOREIGN KEY (tenant_id, account_id) REFERENCES accounts (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE opportunities ADD CONSTRAINT fk_opportunities_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE opportunities ADD CONSTRAINT fk_opportunities_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE opportunities ADD CONSTRAINT fk_opportunities_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE opportunity_stage_history ADD CONSTRAINT fk_opportunity_stage_history_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE opportunity_stage_history ADD CONSTRAINT fk_opportunity_stage_history_opportunity_id FOREIGN KEY (tenant_id, opportunity_id) REFERENCES opportunities (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE opportunity_stage_history ADD CONSTRAINT fk_opportunity_stage_history_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_account_id FOREIGN KEY (tenant_id, account_id) REFERENCES accounts (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_contact_id FOREIGN KEY (tenant_id, contact_id) REFERENCES contacts (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_opportunity_id FOREIGN KEY (tenant_id, opportunity_id) REFERENCES opportunities (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE activities ADD CONSTRAINT fk_activities_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_account_id FOREIGN KEY (tenant_id, account_id) REFERENCES accounts (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_contact_id FOREIGN KEY (tenant_id, contact_id) REFERENCES contacts (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_opportunity_id FOREIGN KEY (tenant_id, opportunity_id) REFERENCES opportunities (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_team_id FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE notifications ADD CONSTRAINT fk_notifications_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE notifications ADD CONSTRAINT fk_notifications_user_id FOREIGN KEY (tenant_id, user_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE notifications ADD CONSTRAINT fk_notifications_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE privacy_requests ADD CONSTRAINT fk_privacy_requests_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE privacy_requests ADD CONSTRAINT fk_privacy_requests_contact_id FOREIGN KEY (tenant_id, contact_id) REFERENCES contacts (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE privacy_requests ADD CONSTRAINT fk_privacy_requests_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE privacy_requests ADD CONSTRAINT fk_privacy_requests_handled_by_id FOREIGN KEY (tenant_id, handled_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE privacy_requests ADD CONSTRAINT fk_privacy_requests_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE import_jobs ADD CONSTRAINT fk_import_jobs_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE import_jobs ADD CONSTRAINT fk_import_jobs_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
