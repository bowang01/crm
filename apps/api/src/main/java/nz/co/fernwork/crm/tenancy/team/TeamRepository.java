package nz.co.fernwork.crm.tenancy.team;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

interface TeamRepository extends Repository<Team, UUID> {

    Team save(Team team);

    Optional<Team> findById(UUID id);
}
