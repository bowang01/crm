package nz.co.fernwork.crm.shared.security;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The feature blocks a role may open, on top of its access scope (docs/domain-model.md, "Data access scope"). A
 * permission opens the whole block; Admin has all of them. A new value needs a migration that widens the
 * ck_roles_permissions check (V39).
 */
@Schema(description = "A feature block a role may use (docs/domain-model.md, \"Data access scope\")", enumAsRef = true)
public enum Permission {
    /** The pool of enquiries. */
    USE_POOL,
    /** The shared inbox of received mail. */
    USE_INBOX,
    /** Segments and campaigns. */
    USE_CAMPAIGNS,
    /** Correcting a lead stage, also reopening a closed lead. */
    CORRECT_STAGE,
    /** Deleting leads and customers. */
    DELETE_RECORDS,
    /** Business settings, lifecycles, sources, price list, templates and connections. */
    MANAGE_SETTINGS,
    /** Changing members' roles and pausing their pool assignments. */
    MANAGE_MEMBERS,
    /** Making and approving invoices from a project. */
    CREATE_INVOICES,
    /** Recording payments on invoices. */
    RECORD_PAYMENTS
}
