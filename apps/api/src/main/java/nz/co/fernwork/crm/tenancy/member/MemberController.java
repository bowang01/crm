package nz.co.fernwork.crm.tenancy.member;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.member.dto.MemberResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Active members, to choose an owner or filter by one. Inviting and changing members come in Sprint 1. */
@RestController
@RequestMapping("/api/v1/members")
class MemberController {

    private final MemberQueries memberQueries;

    MemberController(MemberQueries memberQueries) {
        this.memberQueries = memberQueries;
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
