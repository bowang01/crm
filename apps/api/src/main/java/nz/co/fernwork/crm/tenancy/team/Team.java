package nz.co.fernwork.crm.tenancy.team;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

@Entity
@Table(name = "teams")
public class Team extends BaseEntity {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    protected Team() {}

    Team(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}
