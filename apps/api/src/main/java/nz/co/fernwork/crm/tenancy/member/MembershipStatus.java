package nz.co.fernwork.crm.tenancy.member;

public enum MembershipStatus {
    /**
     * Invited and not accepted yet (docs/adr/0022-member-invitations.md): offered at sign-in, ACTIVE from the first
     * entry into the tenant, and never chosen as an owner or assignee.
     */
    INVITED,
    ACTIVE,
    /** Cannot enter the tenant. */
    INACTIVE
}
