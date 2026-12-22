-- Sprint 15, part 2 (docs/adr/0010-delivery-wrap-up.md): the checklist of a project, its items and the customer's
-- sign-off, and the default items a business starts a checklist from.

ALTER TABLE tenant_settings ADD COLUMN default_checklist_items jsonb NOT NULL DEFAULT '[]'::jsonb;
UPDATE tenant_settings SET default_checklist_items = '["All equipment is on site", "Everything is installed as quoted", "Tested in front of the customer", "Site is left clean", "Use and maintenance explained"]'::jsonb;
COMMENT ON COLUMN tenant_settings.default_checklist_items IS 'Texts (up to 30, 200 characters each) copied into the checklist of a project when it is made.';

COMMENT ON COLUMN audit_logs.action IS 'What was done. LOGIN is written when a user enters a tenant; PERMISSION_CHANGE covers role rules, a member''s role and deactivation; CORRECTION is a privacy request to correct a person; IMPORT is a CSV import; CONNECT and DISCONNECT link or unlink an outside service; CHECKLIST_SIGN and CHECKLIST_REOPEN are the sign-off of a project checklist and taking it back. Values: LOGIN, EXPORT, DELETE, PERMISSION_CHANGE, PURGE, STAGE_CORRECTION, CORRECTION, IMPORT, CONNECT, DISCONNECT, CHECKLIST_SIGN, CHECKLIST_REOPEN.';

CREATE TABLE project_checklists (
    id                      uuid PRIMARY KEY,
    tenant_id               uuid NOT NULL REFERENCES tenants (id),
    created_at              timestamptz NOT NULL DEFAULT now(),
    updated_at              timestamptz NOT NULL DEFAULT now(),
    deleted_at              timestamptz,
    created_by_id           uuid,
    version                 integer NOT NULL DEFAULT 0,
    project_id              uuid NOT NULL,
    signed_at               timestamptz,
    signer_name             varchar(200),
    signed_by_id            uuid,
    signature_attachment_id uuid,
    items_changed_at        timestamptz NOT NULL,
    UNIQUE (tenant_id, id),
    CONSTRAINT ck_project_checklists_sign_off CHECK (
        (signed_at IS NULL AND signer_name IS NULL AND signed_by_id IS NULL AND signature_attachment_id IS NULL)
        OR (signed_at IS NOT NULL AND signer_name IS NOT NULL AND signed_by_id IS NOT NULL AND signature_attachment_id IS NOT NULL)),
    FOREIGN KEY (tenant_id, project_id) REFERENCES projects (tenant_id, id),
    FOREIGN KEY (tenant_id, signed_by_id) REFERENCES tenant_memberships (tenant_id, user_id),
    FOREIGN KEY (tenant_id, signature_attachment_id) REFERENCES attachments (tenant_id, id),
    FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id)
);

CREATE UNIQUE INDEX ux_project_checklists_project ON project_checklists (tenant_id, project_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_project_checklists_signed_by_id ON project_checklists (tenant_id, signed_by_id);
CREATE INDEX ix_project_checklists_signature_attachment_id ON project_checklists (tenant_id, signature_attachment_id);
CREATE INDEX ix_project_checklists_created_by_id ON project_checklists (tenant_id, created_by_id);

COMMENT ON TABLE project_checklists IS 'The checklist of a project and its sign-off by the customer; one per project. Access follows the project.';
COMMENT ON COLUMN project_checklists.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN project_checklists.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN project_checklists.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN project_checklists.updated_at IS 'When the row last changed (UTC).';
COMMENT ON COLUMN project_checklists.deleted_at IS 'Set when the row is hidden.';
COMMENT ON COLUMN project_checklists.created_by_id IS 'Member who made the row.';
COMMENT ON COLUMN project_checklists.version IS 'Optimistic locking counter.';
COMMENT ON COLUMN project_checklists.project_id IS 'The project the checklist belongs to.';
COMMENT ON COLUMN project_checklists.signed_at IS 'When the customer signed off (UTC). Null while not signed off.';
COMMENT ON COLUMN project_checklists.signer_name IS 'The name of the person who signed. Personal information.';
COMMENT ON COLUMN project_checklists.signed_by_id IS 'The member who collected the signature.';
COMMENT ON COLUMN project_checklists.items_changed_at IS 'When the list of items was last saved (UTC); saving always changes the row, so the version moves.';
COMMENT ON COLUMN project_checklists.signature_attachment_id IS 'The file with the drawn signature (PNG). Personal information.';

CREATE TABLE project_checklist_items (
    id            uuid PRIMARY KEY,
    tenant_id     uuid NOT NULL REFERENCES tenants (id),
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    checklist_id  uuid NOT NULL,
    line_no       integer NOT NULL,
    text          varchar(200) NOT NULL,
    is_done       boolean NOT NULL DEFAULT false,
    UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id, checklist_id) REFERENCES project_checklists (tenant_id, id),
    FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id)
);

CREATE UNIQUE INDEX ux_project_checklist_items_line ON project_checklist_items (tenant_id, checklist_id, line_no) WHERE deleted_at IS NULL;
CREATE INDEX ix_project_checklist_items_created_by_id ON project_checklist_items (tenant_id, created_by_id);

COMMENT ON TABLE project_checklist_items IS 'One check of a project checklist.';
COMMENT ON COLUMN project_checklist_items.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN project_checklist_items.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN project_checklist_items.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN project_checklist_items.updated_at IS 'When the row last changed (UTC).';
COMMENT ON COLUMN project_checklist_items.deleted_at IS 'Set when the item was taken off the list.';
COMMENT ON COLUMN project_checklist_items.created_by_id IS 'Member who made the row.';
COMMENT ON COLUMN project_checklist_items.version IS 'Optimistic locking counter.';
COMMENT ON COLUMN project_checklist_items.checklist_id IS 'The checklist the item is on.';
COMMENT ON COLUMN project_checklist_items.line_no IS 'Position on the list, from 1.';
COMMENT ON COLUMN project_checklist_items.text IS 'What has to be checked.';
COMMENT ON COLUMN project_checklist_items.is_done IS 'Whether the check was ticked.';
