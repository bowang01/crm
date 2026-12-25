package nz.co.fernwork.crm.tenancy.role;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface RoleRepository extends Repository<Role, UUID> {

    Role save(Role role);

    List<Role> findAll();

    /** The fixed Admin role of the current tenant; there is one. */
    @Query("select role.id from Role role where role.admin order by role.id limit 1")
    Optional<UUID> findAdministratorId();
}
