package nz.co.fernwork.crm.tenancy.role;

import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

interface RoleRepository extends Repository<Role, UUID> {

    Role save(Role role);

    List<Role> findAll();
}
