package nz.co.fernwork.crm.tenancy.role;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Manages the roles of the current tenant. */
@Service
public class RoleService {

    private final RoleRepository roleRepository;

    RoleService(RoleRepository roleRepository) {
        this.roleRepository = roleRepository;
    }

    /** The roles a new tenant starts with (docs/domain-model.md). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void createDefaultRoles() {
        roleRepository.save(Role.salesRep());
        roleRepository.save(Role.manager());
        roleRepository.save(Role.administrator());
    }

    /** The fixed Admin role of the current tenant, found by its admin flag, not by its name. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID administratorRoleId() {
        return roleRepository.findAdministratorId().orElseThrow(() -> new IllegalStateException("No Admin role"));
    }

    /** Role ids by name, for setting up members. */
    @Transactional(readOnly = true)
    public Map<String, UUID> findRoleIdsByName() {
        return roleRepository.findAll().stream().collect(Collectors.toMap(Role::getName, Role::getId, (a, b) -> a));
    }
}
