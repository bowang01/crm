-- Conversations linked to a lead or customer that was deleted before deleting a record took its conversations
-- along: soft-delete them and their received mail with the record's deleted_at (docs/domain-model.md, "Deleting").

update inbox_messages m
set deleted_at = l.deleted_at, updated_at = l.deleted_at, version = m.version + 1
from conversations c
join leads l on l.tenant_id = c.tenant_id and l.id = c.lead_id
where m.tenant_id = c.tenant_id and m.conversation_id = c.id
  and l.deleted_at is not null and m.deleted_at is null;

update conversations c
set deleted_at = l.deleted_at, updated_at = l.deleted_at, version = c.version + 1
from leads l
where l.tenant_id = c.tenant_id and l.id = c.lead_id
  and l.deleted_at is not null and c.deleted_at is null;

update inbox_messages m
set deleted_at = cu.deleted_at, updated_at = cu.deleted_at, version = m.version + 1
from conversations c
join customers cu on cu.tenant_id = c.tenant_id and cu.id = c.customer_id
where m.tenant_id = c.tenant_id and m.conversation_id = c.id
  and c.lead_id is null and cu.deleted_at is not null and m.deleted_at is null;

update conversations c
set deleted_at = cu.deleted_at, updated_at = cu.deleted_at, version = c.version + 1
from customers cu
where cu.tenant_id = c.tenant_id and cu.id = c.customer_id
  and c.lead_id is null and cu.deleted_at is not null and c.deleted_at is null;
