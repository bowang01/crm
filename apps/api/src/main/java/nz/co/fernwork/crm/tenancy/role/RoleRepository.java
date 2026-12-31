package nz.co.fernwork.crm.tenancy.role;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface RoleRepository extends Repository<Role, UUID> {

    Role save(Role role);

    List<Role> findAll();

    Optional<Role> findById(UUID id);

    /** Locked for a change or a delete, so no member is given the role meanwhile. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select role from Role role where role.id = :id")
    Optional<Role> findAndLockById(UUID id);

    /** Locked for share while a member is given the role, so it is not deleted meanwhile. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select role from Role role where role.id = :id")
    Optional<Role> findAndLockSharedById(UUID id);

    /** Compares with lower(), like the unique name index of V39. */
    @Query("select count(role) > 0 from Role role where lower(role.name) = lower(:name)")
    boolean existsByName(String name);

    @Query("select count(role) > 0 from Role role where lower(role.name) = lower(:name) and role.id <> :id")
    boolean existsByNameOtherThan(String name, UUID id);

    /** The fixed Admin role, locked while an admin loses it, so two admins cannot take it from each other at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select role from Role role where role.admin")
    Optional<Role> findAndLockAdministrator();

    /** The fixed Admin role of the current tenant; there is one. */
    @Query("select role.id from Role role where role.admin order by role.id limit 1")
    Optional<UUID> findAdministratorId();

    void flush();
}
