package nz.co.fernwork.crm.tenancy.team;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/**
 * A team of a tenant. Members whose role has team scope see the records of everybody in it (docs/domain-model.md,
 * "Members, teams and roles"). Names are unique in the tenant, case ignored.
 */
@Entity
@Table(name = "teams")
public class Team extends BaseEntity {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    protected Team() {}

    Team(String name) {
        this.name = name.strip();
    }

    public String getName() {
        return name;
    }

    void rename(String newName) {
        this.name = newName.strip();
    }

    /** Only once nobody is in the team any more; TeamService checks that first. */
    void delete(Instant now) {
        markDeleted(now);
    }
}
