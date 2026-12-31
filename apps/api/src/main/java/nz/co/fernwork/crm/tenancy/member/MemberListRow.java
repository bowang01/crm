package nz.co.fernwork.crm.tenancy.member;

import java.util.UUID;

/** An active member as the queries select it; team id and name are null without a team. */
record MemberListRow(UUID userId, String name, UUID teamId, String teamName, boolean acceptingWork) {}
