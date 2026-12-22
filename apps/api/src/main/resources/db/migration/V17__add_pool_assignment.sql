-- Sprint 16, part 2 (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md): mail to a platform source is
-- kept in the shared inbox and its pool enquiry links to the conversation; a website or platform source assigns
-- its enquiries by hand (the pool) or at once to a chosen member; a member can pause automatic assignments.
-- The source of customers and leads and the enquiry type of leads become optional
-- (docs/adr/0012-optional-source-and-enquiry-type.md), so any pool enquiry can be claimed in one click.

ALTER TABLE customers ALTER COLUMN source_id DROP NOT NULL;
ALTER TABLE leads ALTER COLUMN source_id DROP NOT NULL;
COMMENT ON COLUMN customers.source_id IS 'Where the personal data came from, when known. Null: not recorded. Cannot change once set.';
COMMENT ON COLUMN leads.source_id IS 'Where the personal data came from, when known. Null: not recorded. Cannot change once set.';
COMMENT ON COLUMN leads.enquiry_type_id IS 'What the customer asks for. Null: not known yet.';

ALTER TABLE pool_enquiries ADD COLUMN conversation_id uuid;
COMMENT ON COLUMN pool_enquiries.conversation_id IS 'The shared conversation of the mail the enquiry came in, for platform mail. Null for website forms.';
-- Only the conversation id is cleared: the privacy purge may remove a conversation before the enquiry
ALTER TABLE pool_enquiries ADD CONSTRAINT fk_pool_enquiries_conversation_id FOREIGN KEY (tenant_id, conversation_id) REFERENCES conversations (tenant_id, id) ON DELETE SET NULL (conversation_id);
CREATE INDEX ix_pool_enquiries_conversation_id ON pool_enquiries (tenant_id, conversation_id) WHERE conversation_id IS NOT NULL;

ALTER TABLE lead_sources ADD COLUMN assign_mode varchar(30) NOT NULL DEFAULT 'MANUAL';
ALTER TABLE lead_sources ADD COLUMN assign_to_user_id uuid;
ALTER TABLE lead_sources ADD COLUMN default_enquiry_type_id uuid;
COMMENT ON COLUMN lead_sources.assign_mode IS 'MANUAL: enquiries wait in the pool. AUTO: each new enquiry becomes a lead of assign_to_user_id at once.';
COMMENT ON COLUMN lead_sources.assign_to_user_id IS 'AUTO only: the member who gets the enquiries.';
COMMENT ON COLUMN lead_sources.default_enquiry_type_id IS 'The enquiry type of a lead made from an enquiry that names none. Optional: without it such a lead has no type.';
ALTER TABLE lead_sources ADD CONSTRAINT ck_lead_sources_assign_mode CHECK (assign_mode IN ('MANUAL', 'AUTO'));
ALTER TABLE lead_sources ADD CONSTRAINT ck_lead_sources_auto CHECK (
    assign_mode = 'MANUAL' OR (assign_to_user_id IS NOT NULL AND kind IN ('WEBSITE', 'PLATFORM')));
ALTER TABLE lead_sources ADD CONSTRAINT fk_lead_sources_assign_to_user_id FOREIGN KEY (tenant_id, assign_to_user_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE lead_sources ADD CONSTRAINT fk_lead_sources_default_enquiry_type_id FOREIGN KEY (tenant_id, default_enquiry_type_id) REFERENCES enquiry_types (tenant_id, id) ON DELETE RESTRICT;
CREATE INDEX ix_lead_sources_assign_to_user_id ON lead_sources (tenant_id, assign_to_user_id) WHERE assign_to_user_id IS NOT NULL;
CREATE INDEX ix_lead_sources_default_enquiry_type_id ON lead_sources (tenant_id, default_enquiry_type_id) WHERE default_enquiry_type_id IS NOT NULL;

ALTER TABLE tenant_memberships ADD COLUMN accepting_work boolean NOT NULL DEFAULT true;
COMMENT ON COLUMN tenant_memberships.accepting_work IS 'False pauses automatic pool assignments to the member; nothing else changes.';
