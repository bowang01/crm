package nz.co.fernwork.crm.shared.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.FilterDef;
import org.hibernate.annotations.ParamDef;

/**
 * A record with an owner: customers, leads, projects and the rows that belong to them. The access-scope
 * filter limits every query, also loading by id, to what the role of the current member may open
 * (docs/domain-model.md, "Data access scope"). Owner and team always change together.
 */
@MappedSuperclass
@FilterDef(
        name = OwnedEntity.ACCESS_SCOPE_FILTER,
        defaultCondition = "(:scopeAll or owner_id is null or owner_id = :scopeUserId or team_id = :scopeTeamId)",
        parameters = {
            @ParamDef(name = "scopeAll", type = Boolean.class, resolver = AccessScopeParameters.All.class),
            @ParamDef(name = "scopeUserId", type = UUID.class, resolver = AccessScopeParameters.UserId.class),
            @ParamDef(name = "scopeTeamId", type = UUID.class, resolver = AccessScopeParameters.TeamId.class)
        },
        autoEnabled = true,
        applyToLoadByKey = true)
@Filter(name = OwnedEntity.ACCESS_SCOPE_FILTER)
public abstract class OwnedEntity extends BaseEntity {

    /** Switched off only in the reviewed exceptions of docs/architecture.md. */
    public static final String ACCESS_SCOPE_FILTER = "accessScope";

    @Column(name = "owner_id")
    private UUID ownerId;

    @Column(name = "team_id")
    private UUID teamId;

    public Optional<UUID> getOwnerId() {
        return Optional.ofNullable(ownerId);
    }

    public Optional<UUID> getTeamId() {
        return Optional.ofNullable(teamId);
    }

    /** The new owner with their team in this tenant. */
    protected void assignOwner(UUID owner, Optional<UUID> team) {
        ownerId = owner;
        teamId = team.orElse(null);
    }
}
