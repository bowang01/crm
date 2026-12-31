package nz.co.fernwork.crm.tenancy.member;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.member.dto.ChangeAcceptingWorkRequest;
import nz.co.fernwork.crm.tenancy.member.dto.ChangeMemberRoleRequest;
import nz.co.fernwork.crm.tenancy.member.dto.ManagedMemberResponse;
import nz.co.fernwork.crm.tenancy.member.dto.MemberResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Active members, to choose an owner or filter by one; the members list and role changes for those who manage
 * members. Inviting, changing the team and deactivating come later in Sprint 1.
 */
@RestController
@RequestMapping("/api/v1/members")
class MemberController {

    private final MemberQueries memberQueries;
    private final MembershipService membershipService;

    MemberController(MemberQueries memberQueries, MembershipService membershipService) {
        this.memberQueries = memberQueries;
        this.membershipService = membershipService;
    }

    /**
     * Pauses or resumes automatic pool assignments to a member: one's own, or anybody's with the switch "manage
     * members".
     */
    @PutMapping("/{id}/accepting-work")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeAcceptingWork(@PathVariable UUID id, @Valid @RequestBody ChangeAcceptingWorkRequest body) {
        membershipService.changeAcceptingWork(id, body.acceptingWork());
    }

    /** Gives an active member another role: admins, or members who manage members (not for the Admin role). */
    @PutMapping("/{id}/role")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeMemberRole(@PathVariable UUID id, @Valid @RequestBody ChangeMemberRoleRequest body) {
        membershipService.changeRole(id, body.roleId(), body.version());
    }

    /** Every member with role, team and status, for admins and members who manage members. */
    @GetMapping("/manage")
    PageResponse<ManagedMemberResponse> listManagedMembers(
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return memberQueries.listManaged(new PageParams(page, pageSize));
    }

    @GetMapping
    PageResponse<MemberResponse> listMembers(
            @RequestParam Optional<@Size(max = 100) String> q,
            @RequestParam Optional<MemberReach> reach,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return memberQueries.list(q, reach, new PageParams(page, pageSize));
    }
}
