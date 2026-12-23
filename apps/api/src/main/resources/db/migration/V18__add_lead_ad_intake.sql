-- Lead ads (docs/adr/0013-lead-ad-intake.md): Google Ads lead forms and Meta (Facebook and Instagram) lead ads
-- deliver their leads to the pool. A platform may deliver a lead more than once, so a pool enquiry keeps the
-- platform's id of the lead and the same lead is stored only once per source. The Facebook Pages a business
-- connected keep their page access token, encrypted.

ALTER TABLE pool_enquiries ADD COLUMN external_id varchar(100);
COMMENT ON COLUMN pool_enquiries.external_id IS 'The platform''s id of the lead (google:<lead_id>, meta:<leadgen_id>), so a lead delivered twice is stored once. Null for website forms and mail.';
-- Deleted rows count too: a lead discarded or purged is not taken in again when it is delivered again
CREATE UNIQUE INDEX ux_pool_enquiries_external_id ON pool_enquiries (tenant_id, source_id, external_id) WHERE external_id IS NOT NULL;

CREATE TABLE meta_pages (
    id                   uuid PRIMARY KEY,
    tenant_id            uuid NOT NULL REFERENCES tenants (id),
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    deleted_at           timestamptz,
    created_by_id        uuid,
    version              integer NOT NULL DEFAULT 0,
    page_id              varchar(40) NOT NULL,
    page_name            varchar(200) NOT NULL,
    page_token_encrypted text,
    status               varchar(30) NOT NULL,
    source_id            uuid,
    subscribed           boolean NOT NULL DEFAULT false,
    connected_at         timestamptz NOT NULL,
    connected_by_id      uuid NOT NULL,
    UNIQUE (tenant_id, id),
    CONSTRAINT ck_meta_pages_status CHECK (status IN ('ACTIVE', 'NEEDS_RECONNECT')),
    CONSTRAINT ck_meta_pages_token CHECK (deleted_at IS NOT NULL OR page_token_encrypted IS NOT NULL),
    FOREIGN KEY (tenant_id, source_id) REFERENCES lead_sources (tenant_id, id),
    FOREIGN KEY (tenant_id, connected_by_id) REFERENCES tenant_memberships (tenant_id, user_id),
    FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id)
);

CREATE UNIQUE INDEX ux_meta_pages_page ON meta_pages (tenant_id, page_id) WHERE deleted_at IS NULL;
-- The webhook finds the businesses of a page before any tenant is known
CREATE INDEX ix_meta_pages_page_id ON meta_pages (page_id) WHERE deleted_at IS NULL AND source_id IS NOT NULL;
CREATE INDEX ix_meta_pages_source_id ON meta_pages (tenant_id, source_id) WHERE source_id IS NOT NULL;
CREATE INDEX ix_meta_pages_connected_by_id ON meta_pages (tenant_id, connected_by_id);
CREATE INDEX ix_meta_pages_created_by_id ON meta_pages (tenant_id, created_by_id);

COMMENT ON TABLE meta_pages IS 'A Facebook Page a business connected; its lead ads (Facebook and Instagram) go to the pool of the chosen source.';
COMMENT ON COLUMN meta_pages.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN meta_pages.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN meta_pages.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN meta_pages.updated_at IS 'When the row last changed (UTC).';
COMMENT ON COLUMN meta_pages.deleted_at IS 'Set when the business disconnected Facebook; the token is cleared then.';
COMMENT ON COLUMN meta_pages.created_by_id IS 'Member who created the row.';
COMMENT ON COLUMN meta_pages.version IS 'Optimistic locking counter.';
COMMENT ON COLUMN meta_pages.page_id IS 'The Facebook Page id, as the lead webhook sends it.';
COMMENT ON COLUMN meta_pages.page_name IS 'Name of the Page, shown in the settings.';
COMMENT ON COLUMN meta_pages.page_token_encrypted IS 'Page access token, AES-GCM encrypted. Null only after a disconnect.';
COMMENT ON COLUMN meta_pages.status IS 'Whether the token works. Values: ACTIVE, NEEDS_RECONNECT.';
COMMENT ON COLUMN meta_pages.source_id IS 'The platform source whose pool gets the leads of this Page. Null: the Page is connected but its leads are not taken in.';
COMMENT ON COLUMN meta_pages.subscribed IS 'Whether the app was subscribed to the Page''s leadgen events.';
COMMENT ON COLUMN meta_pages.connected_at IS 'When the Page was last connected (UTC).';
COMMENT ON COLUMN meta_pages.connected_by_id IS 'Member who connected the Page.';
