-- Roles keep their permissions as a set of feature blocks instead of one boolean column per switch
-- (docs/domain-model.md, "Members, teams and roles"), so roles can be set up per tenant and a new feature block is
-- one more value. The nine boolean columns are copied into the set and dropped. Admin keeps an empty set: is_admin
-- already allows everything.

ALTER TABLE roles ADD COLUMN permissions varchar(40)[] NOT NULL DEFAULT '{}';

UPDATE roles
SET permissions = array_remove(ARRAY[
        CASE WHEN can_use_pool THEN 'USE_POOL' END,
        CASE WHEN can_use_inbox THEN 'USE_INBOX' END,
        CASE WHEN can_use_campaigns THEN 'USE_CAMPAIGNS' END,
        CASE WHEN can_correct_stage THEN 'CORRECT_STAGE' END,
        CASE WHEN can_delete THEN 'DELETE_RECORDS' END,
        CASE WHEN can_manage_settings THEN 'MANAGE_SETTINGS' END,
        CASE WHEN can_manage_members THEN 'MANAGE_MEMBERS' END,
        CASE WHEN can_create_invoices THEN 'CREATE_INVOICES' END,
        CASE WHEN can_record_payments THEN 'RECORD_PAYMENTS' END
    ]::varchar(40)[], NULL)
WHERE NOT is_admin;

ALTER TABLE roles ADD CONSTRAINT ck_roles_permissions CHECK (permissions <@ ARRAY[
    'USE_POOL', 'USE_INBOX', 'USE_CAMPAIGNS', 'CORRECT_STAGE', 'DELETE_RECORDS',
    'MANAGE_SETTINGS', 'MANAGE_MEMBERS', 'CREATE_INVOICES', 'RECORD_PAYMENTS'
]::varchar(40)[]);

ALTER TABLE roles
    DROP COLUMN can_use_pool,
    DROP COLUMN can_use_inbox,
    DROP COLUMN can_use_campaigns,
    DROP COLUMN can_correct_stage,
    DROP COLUMN can_delete,
    DROP COLUMN can_manage_settings,
    DROP COLUMN can_manage_members,
    DROP COLUMN can_create_invoices,
    DROP COLUMN can_record_payments;

-- Role names are unique with case ignored, like the setting names of V3
DROP INDEX ux_roles_name;
CREATE UNIQUE INDEX ux_roles_name ON roles (tenant_id, lower(name)) WHERE deleted_at IS NULL;

COMMENT ON COLUMN roles.permissions IS 'Feature blocks members may use. Values: USE_POOL, USE_INBOX, USE_CAMPAIGNS, CORRECT_STAGE, DELETE_RECORDS, MANAGE_SETTINGS, MANAGE_MEMBERS, CREATE_INVOICES, RECORD_PAYMENTS. Empty for Admin, which may do everything.';
COMMENT ON COLUMN roles.name IS 'Role name. Unique per tenant, case ignored.';
