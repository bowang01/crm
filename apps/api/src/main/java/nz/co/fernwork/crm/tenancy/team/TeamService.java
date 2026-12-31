package nz.co.fernwork.crm.tenancy.team;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages the teams of the current tenant. Sprint 1 adds the endpoints and the rules for deleting. */
@Service
public class TeamService {

    private final TeamRepository teamRepository;

    TeamService(TeamRepository teamRepository) {
        this.teamRepository = teamRepository;
    }

    @Transactional
    public UUID create(String name) {
        return teamRepository.save(new Team(name)).getId();
    }
}
