package nz.co.fernwork.crm.tenancy.team;

/** Rules about teams that need no database (docs/domain-model.md, "Members, teams and roles"). */
final class TeamRules {

    private TeamRules() {}

    /**
     * A team is marked as having no manager when it has active members and none of them has a role with team scope.
     * An empty team is not marked: there is nobody to manage yet.
     */
    static boolean noManager(long activeMembers, long activeMembersWithTeamScope) {
        return activeMembers > 0 && activeMembersWithTeamScope == 0;
    }
}
