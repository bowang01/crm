ALTER TABLE tenants ADD COLUMN campaign_attempt_times timestamptz[] NOT NULL DEFAULT '{}';
COMMENT ON COLUMN tenants.campaign_attempt_times IS 'Anonymous rolling 24-hour campaign send reservations.';

CREATE TABLE campaigns (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL REFERENCES tenants (id),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    deleted_at timestamptz,
    created_by_id uuid,
    version integer NOT NULL DEFAULT 0,
    name varchar(200) NOT NULL,
    segment_id uuid NOT NULL,
    owner_id uuid NOT NULL,
    team_id uuid,
    subject varchar(300),
    body text,
    status varchar(30) NOT NULL CHECK (status IN ('DRAFT', 'SCHEDULED', 'PAUSED', 'SENT')),
    repeat_every varchar(30) NOT NULL CHECK (repeat_every IN ('ONCE', 'WEEKLY', 'MONTHLY')),
    first_send_at timestamptz,
    next_send_at timestamptz,
    UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id, segment_id) REFERENCES segments (tenant_id, id),
    FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id),
    FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id),
    FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id)
);

CREATE INDEX ix_campaigns_created ON campaigns (tenant_id, created_at DESC);
CREATE INDEX ix_campaigns_segment ON campaigns (tenant_id, segment_id);
CREATE INDEX ix_campaigns_owner ON campaigns (tenant_id, owner_id);
CREATE INDEX ix_campaigns_team ON campaigns (tenant_id, team_id);
CREATE INDEX ix_campaigns_created_by ON campaigns (tenant_id, created_by_id);
CREATE INDEX ix_campaigns_due ON campaigns (next_send_at, tenant_id) WHERE status = 'SCHEDULED' AND deleted_at IS NULL;

COMMENT ON TABLE campaigns IS 'Email marketing campaigns owned by a member.';
COMMENT ON COLUMN campaigns.id IS 'Primary key.';
COMMENT ON COLUMN campaigns.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN campaigns.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN campaigns.updated_at IS 'When the row last changed (UTC).';
COMMENT ON COLUMN campaigns.deleted_at IS 'When the row was soft-deleted (UTC).';
COMMENT ON COLUMN campaigns.created_by_id IS 'Member who created the row, if any.';
COMMENT ON COLUMN campaigns.version IS 'Version for detecting simultaneous edits.';
COMMENT ON COLUMN campaigns.name IS 'Name shown to the business.';
COMMENT ON COLUMN campaigns.segment_id IS 'Saved audience rule.';
COMMENT ON COLUMN campaigns.owner_id IS 'Member whose access determines the audience.';
COMMENT ON COLUMN campaigns.team_id IS 'Team of the owner.';
COMMENT ON COLUMN campaigns.subject IS 'Subject template, required to schedule.';
COMMENT ON COLUMN campaigns.body IS 'Plain text template, required to schedule.';
COMMENT ON COLUMN campaigns.status IS 'Values: DRAFT, SCHEDULED, PAUSED, SENT.';
COMMENT ON COLUMN campaigns.repeat_every IS 'Values: ONCE, WEEKLY, MONTHLY.';
COMMENT ON COLUMN campaigns.first_send_at IS 'First scheduled time, which anchors repeats (UTC).';
COMMENT ON COLUMN campaigns.next_send_at IS 'Next occurrence, when scheduled (UTC).';

CREATE TABLE campaign_recipients (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL REFERENCES tenants (id),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    deleted_at timestamptz,
    created_by_id uuid,
    version integer NOT NULL DEFAULT 0,
    campaign_id uuid NOT NULL,
    customer_id uuid NOT NULL,
    send_at timestamptz NOT NULL,
    anchor_at timestamptz,
    to_address varchar(256) NOT NULL,
    status varchar(30) NOT NULL CHECK (status IN ('QUEUED', 'SENDING', 'SENT', 'DELIVERED', 'FAILED', 'BOUNCED')),
    error_code varchar(60),
    provider_message_id varchar(100),
    unsubscribe_token varchar(40) NOT NULL UNIQUE,
    sent_at timestamptz,
    attempted_at timestamptz,
    complained_at timestamptz,
    UNIQUE (tenant_id, id),
    UNIQUE (tenant_id, campaign_id, customer_id, send_at),
    FOREIGN KEY (tenant_id, campaign_id) REFERENCES campaigns (tenant_id, id),
    FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id),
    FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id)
);

CREATE UNIQUE INDEX ux_campaign_recipients_anchor ON campaign_recipients (tenant_id, campaign_id, customer_id, anchor_at)
    WHERE anchor_at IS NOT NULL;
CREATE INDEX ix_campaign_recipients_customer ON campaign_recipients (tenant_id, customer_id);
CREATE INDEX ix_campaign_recipients_provider ON campaign_recipients (provider_message_id) WHERE provider_message_id IS NOT NULL;
CREATE INDEX ix_campaign_recipients_pending ON campaign_recipients (tenant_id, send_at, id)
    WHERE status IN ('QUEUED', 'SENDING') AND deleted_at IS NULL;
CREATE INDEX ix_campaign_recipients_created_by ON campaign_recipients (tenant_id, created_by_id);

COMMENT ON TABLE campaign_recipients IS 'One customer selected for one campaign occurrence.';
COMMENT ON COLUMN campaign_recipients.id IS 'Primary key.';
COMMENT ON COLUMN campaign_recipients.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN campaign_recipients.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN campaign_recipients.updated_at IS 'When the row last changed (UTC).';
COMMENT ON COLUMN campaign_recipients.deleted_at IS 'When the row was soft-deleted (UTC).';
COMMENT ON COLUMN campaign_recipients.created_by_id IS 'Member who created the row, if any.';
COMMENT ON COLUMN campaign_recipients.version IS 'Version for detecting simultaneous edits.';
COMMENT ON COLUMN campaign_recipients.campaign_id IS 'Campaign being sent.';
COMMENT ON COLUMN campaign_recipients.customer_id IS 'Customer who was selected.';
COMMENT ON COLUMN campaign_recipients.send_at IS 'Scheduled occurrence (UTC).';
COMMENT ON COLUMN campaign_recipients.anchor_at IS 'Exact event used to prevent repeat reminders (UTC).';
COMMENT ON COLUMN campaign_recipients.to_address IS 'Email address selected for this send.';
COMMENT ON COLUMN campaign_recipients.status IS 'Values: QUEUED, SENDING, SENT, DELIVERED, FAILED, BOUNCED.';
COMMENT ON COLUMN campaign_recipients.error_code IS 'Stable reason for a failed send.';
COMMENT ON COLUMN campaign_recipients.provider_message_id IS 'Message ID assigned by the email provider.';
COMMENT ON COLUMN campaign_recipients.unsubscribe_token IS 'Random token that authorizes an email opt-out.';
COMMENT ON COLUMN campaign_recipients.sent_at IS 'When the provider accepted the email (UTC).';
COMMENT ON COLUMN campaign_recipients.attempted_at IS 'When a place in the rolling limit was reserved (UTC).';
COMMENT ON COLUMN campaign_recipients.complained_at IS 'When the first spam complaint was processed (UTC).';
