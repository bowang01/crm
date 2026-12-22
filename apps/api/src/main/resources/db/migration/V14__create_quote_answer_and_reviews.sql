-- Sprint 15, part 1 (docs/adr/0010-delivery-wrap-up.md): the customer answers a quote online, and is asked
-- how a finished project went.

ALTER TABLE quotes ADD COLUMN answer_token varchar(43);
-- Quotes sent before this sprint get a random token too (two random UUIDs, 244 random bits, as hex)
UPDATE quotes SET answer_token = substr(replace(gen_random_uuid()::text || gen_random_uuid()::text, '-', ''), 1, 43);
ALTER TABLE quotes ALTER COLUMN answer_token SET NOT NULL;
ALTER TABLE quotes ADD COLUMN answered_at timestamptz;
ALTER TABLE quotes ADD COLUMN answered_by_name varchar(200);
ALTER TABLE quotes ADD COLUMN answer_note varchar(1000);
CREATE UNIQUE INDEX ux_quotes_answer_token ON quotes (answer_token);

COMMENT ON COLUMN quotes.answer_token IS 'Random secret in the customer link of the quote. Unique across tenants, because it is looked up before a tenant is known. Never changes.';
COMMENT ON COLUMN quotes.answered_at IS 'When the customer answered online (UTC). Null when answered by hand or not at all.';
COMMENT ON COLUMN quotes.answered_by_name IS 'The name the customer typed when accepting online. Personal information.';
COMMENT ON COLUMN quotes.answer_note IS 'The reason the customer gave when declining online. Personal information.';

ALTER TABLE tenant_settings ADD COLUMN review_auto_request boolean NOT NULL DEFAULT false;
COMMENT ON COLUMN tenant_settings.review_auto_request IS 'Ask the customer for a review when a project first becomes Completed.';

COMMENT ON COLUMN notifications.type IS 'What happened; the UI builds the text from it. Values: TASK_DUE, RECORD_ASSIGNED, MENTION, QUOTE_ACCEPTED, QUOTE_DECLINED, INVOICE_OVERDUE, REPLY_RECEIVED, REVIEW_RECEIVED.';

CREATE TABLE reviews (
    id              uuid PRIMARY KEY,
    tenant_id       uuid NOT NULL REFERENCES tenants (id),
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    deleted_at      timestamptz,
    created_by_id   uuid,
    version         integer NOT NULL DEFAULT 0,
    owner_id        uuid NOT NULL,
    team_id         uuid,
    customer_id     uuid NOT NULL,
    project_id      uuid NOT NULL,
    token           varchar(43) NOT NULL,
    requested_at    timestamptz NOT NULL,
    requested_by_id uuid,
    rating          integer,
    comment         varchar(2000),
    answered_at     timestamptz,
    UNIQUE (tenant_id, id),
    CONSTRAINT ck_reviews_answer CHECK ((rating IS NULL) = (answered_at IS NULL)),
    FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id),
    FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id),
    FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id),
    FOREIGN KEY (tenant_id, requested_by_id) REFERENCES tenant_memberships (tenant_id, user_id),
    FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id),
    FOREIGN KEY (tenant_id, project_id) REFERENCES projects (tenant_id, id)
);

CREATE UNIQUE INDEX ux_reviews_project ON reviews (tenant_id, project_id) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX ux_reviews_token ON reviews (token);
CREATE INDEX ix_reviews_customer_id ON reviews (tenant_id, customer_id);
CREATE INDEX ix_reviews_owner_id ON reviews (tenant_id, owner_id);
CREATE INDEX ix_reviews_team_id ON reviews (tenant_id, team_id);
CREATE INDEX ix_reviews_created_by_id ON reviews (tenant_id, created_by_id);
CREATE INDEX ix_reviews_requested_by_id ON reviews (tenant_id, requested_by_id);

COMMENT ON TABLE reviews IS 'A customer''s review of a finished project; one per project. Access follows the project.';
COMMENT ON COLUMN reviews.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN reviews.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN reviews.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN reviews.updated_at IS 'When the row last changed (UTC).';
COMMENT ON COLUMN reviews.deleted_at IS 'Set when the row is hidden.';
COMMENT ON COLUMN reviews.created_by_id IS 'Member who made the row; null when it was made automatically.';
COMMENT ON COLUMN reviews.version IS 'Optimistic locking counter.';
COMMENT ON COLUMN reviews.owner_id IS 'Owner of the project when the customer was asked; the member told about the answer.';
COMMENT ON COLUMN reviews.team_id IS 'The owner''s team at that time.';
COMMENT ON COLUMN reviews.customer_id IS 'The customer of the project.';
COMMENT ON COLUMN reviews.project_id IS 'The reviewed project.';
COMMENT ON COLUMN reviews.token IS 'Random secret in the customer link. Unique across tenants, because it is looked up before a tenant is known.';
COMMENT ON COLUMN reviews.requested_at IS 'When the request email was last sent (UTC).';
COMMENT ON COLUMN reviews.requested_by_id IS 'Member who asked; null when asked automatically.';
COMMENT ON COLUMN reviews.rating IS 'Stars, 1 to 5. Null until the customer answers.';
COMMENT ON COLUMN reviews.comment IS 'What the customer wrote. Personal information.';
COMMENT ON COLUMN reviews.answered_at IS 'When the customer answered (UTC).';
