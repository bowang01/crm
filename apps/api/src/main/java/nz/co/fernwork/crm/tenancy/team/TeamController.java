package nz.co.fernwork.crm.tenancy.team;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.team.dto.CreateTeamRequest;
import nz.co.fernwork.crm.tenancy.team.dto.RenameTeamRequest;
import nz.co.fernwork.crm.tenancy.team.dto.TeamResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The teams of the business, for admins and members who manage members. */
@RestController
@RequestMapping("/api/v1/teams")
class TeamController {

    private final TeamService teamService;

    TeamController(TeamService teamService) {
        this.teamService = teamService;
    }

    @GetMapping
    PageResponse<TeamResponse> listTeams(
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return teamService.list(new PageParams(page, pageSize));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    TeamResponse createTeam(@Valid @RequestBody CreateTeamRequest body) {
        return teamService.create(body.name());
    }

    @PutMapping("/{id}")
    TeamResponse renameTeam(@PathVariable UUID id, @Valid @RequestBody RenameTeamRequest body) {
        return teamService.rename(id, body.name(), body.version());
    }

    /** IN_USE while the team has members, invited and deactivated ones included. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteTeam(@PathVariable UUID id) {
        teamService.delete(id);
    }
}
