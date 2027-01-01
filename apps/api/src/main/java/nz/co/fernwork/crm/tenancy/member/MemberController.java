package nz.co.fernwork.crm.tenancy.member;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.member.dto.ChangeAcceptingWorkRequest;
import nz.co.fernwork.crm.tenancy.member.dto.ChangeMemberRoleRequest;
import nz.co.fernwork.crm.tenancy.member.dto.ChangeMemberTeamRequest;
import nz.co.fernwork.crm.tenancy.member.dto.DeactivateMemberRequest;
import nz.co.fernwork.crm.tenancy.member.dto.InvitationResponse;
import nz.co.fernwork.crm.tenancy.member.dto.InviteMemberRequest;
import nz.co.fernwork.crm.tenancy.member.dto.ManagedMemberResponse;
import nz.co.fernwork.crm.tenancy.member.dto.MemberResponse;
import nz.co.fernwork.crm.tenancy.member.dto.OpenWorkResponse;
import nz.co.fernwork.crm.tenancy.member.dto.ReactivateMemberRequest;
import nz.co.fernwork.crm.tenancy.spi.MemberWorkListener;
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

/**
 * Active members, to choose an owner or filter by one; the members list and role changes for those who manage
 * members; inviting (docs/adr/0022-member-invitations.md); changing the team, deactivating and bringing back
 * (docs/adr/0023).
 */
@RestController
@RequestMapping("/api/v1/members")
class MemberController {

    private final MemberQueries memberQueries;
    private final MembershipService membershipService;
    private final MemberInvitationService memberInvitationService;
    private final InvitationMailer invitationMailer;

    MemberController(
            MemberQueries memberQueries,
            MembershipService membershipService,
            MemberInvitationService memberInvitationService,
            InvitationMailer invitationMailer) {
        this.memberQueries = memberQueries;
        this.membershipService = membershipService;
        this.memberInvitationService = memberInvitationService;
        this.invitationMailer = invitationMailer;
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

    /**
     * Moves a member to another team, or to none; the records they own move along (docs/adr/0023). Admins, or
     * members who manage members for members whose role is within their own, not themselves.
     */
    @PutMapping("/{id}/team")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeMemberTeam(@PathVariable UUID id, @Valid @RequestBody ChangeMemberTeamRequest body) {
        membershipService.changeTeam(id, body.teamId(), body.version());
    }

    /** The open work that would move to the successor if the member were deactivated. */
    @GetMapping("/{id}/open-work")
    OpenWorkResponse getOpenWork(@PathVariable UUID id) {
        Map<MemberWorkListener.OpenWork, Long> work = membershipService.openWork(id);
        return new OpenWorkResponse(
                work.get(MemberWorkListener.OpenWork.CUSTOMERS),
                work.get(MemberWorkListener.OpenWork.LEADS),
                work.get(MemberWorkListener.OpenWork.PROJECTS),
                work.get(MemberWorkListener.OpenWork.TASKS),
                work.get(MemberWorkListener.OpenWork.MEETINGS));
    }

    /**
     * Deactivates an active member; their open work moves to the successor (docs/adr/0023). CANNOT_DEACTIVATE_SELF
     * for oneself.
     */
    @PostMapping("/{id}/deactivate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deactivateMember(@PathVariable UUID id, @Valid @RequestBody DeactivateMemberRequest body) {
        membershipService.deactivate(id, body.successorId(), body.version());
    }

    /** Brings a deactivated member back with their role and team; the work that moved stays where it went. */
    @PostMapping("/{id}/reactivate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reactivateMember(@PathVariable UUID id, @Valid @RequestBody ReactivateMemberRequest body) {
        membershipService.reactivate(id, body.version());
    }

    /**
     * Invites somebody with a role (docs/adr/0022-member-invitations.md): admins, or members who manage members, with
     * a role within their own. The email goes out after the invitation is saved; a failed send leaves the invitation
     * and answers emailSent false. ALREADY_MEMBER for somebody who already is a member, invited or deactivated.
     */
    @PostMapping("/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    InvitationResponse inviteMember(@Valid @RequestBody InviteMemberRequest body) {
        return sent(memberInvitationService.invite(body.name(), body.email(), body.roleId(), body.teamId()));
    }

    /** Sends an invitation not accepted yet again, with a new set-up link for somebody without a password. */
    @PostMapping("/{id}/invitation/resend")
    InvitationResponse resendInvitation(@PathVariable UUID id) {
        return sent(memberInvitationService.resend(id));
    }

    /** Takes back an invitation not accepted yet; its set-up link stops working. */
    @DeleteMapping("/{id}/invitation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancelInvitation(@PathVariable UUID id) {
        memberInvitationService.cancel(id);
    }

    /** The transaction has committed: only now the email goes out. */
    private InvitationResponse sent(MemberInvitationService.Invitation invitation) {
        boolean emailSent = invitationMailer.send(invitation);
        return new InvitationResponse(invitation.userId(), emailSent, invitation.setupToken());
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
