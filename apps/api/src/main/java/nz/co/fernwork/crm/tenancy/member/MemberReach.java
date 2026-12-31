package nz.co.fernwork.crm.tenancy.member;

/**
 * Which members a list is limited to. CREATE: those the current member may create records for.
 * HAND_OVER: those they may hand work over to.
 */
public enum MemberReach {
    CREATE,
    HAND_OVER
}
