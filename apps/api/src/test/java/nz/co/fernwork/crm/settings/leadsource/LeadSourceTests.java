package nz.co.fernwork.crm.settings.leadsource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class LeadSourceTests {

    private static final Optional<UUID> MEMBER = Optional.of(UUID.randomUUID());
    private static final Optional<UUID> TYPE = Optional.of(UUID.randomUUID());

    @Test
    void automaticAssignmentNeedsAPoolSourceAndAMemberButNoType() {
        LeadSource manual = new LeadSource("Phone", LeadSourceKind.MANUAL, false);
        LeadSource website = new LeadSource("Website form", LeadSourceKind.WEBSITE, false);

        assertRefused(() -> manual.assign(AssignMode.AUTO, MEMBER, TYPE));
        assertRefused(() -> website.assign(AssignMode.AUTO, Optional.empty(), TYPE));

        website.assign(AssignMode.AUTO, MEMBER, Optional.empty());

        assertThat(website.getAssignMode()).isEqualTo(AssignMode.AUTO);
        assertThat(website.getAssignToUserId()).isEqualTo(MEMBER);
        assertThat(website.getDefaultEnquiryTypeId()).isEmpty();
    }

    @Test
    void backToManualForgetsTheMemberButMayKeepTheType() {
        LeadSource platform = new LeadSource("Builder platform", LeadSourceKind.PLATFORM, true);
        platform.assign(AssignMode.AUTO, MEMBER, TYPE);

        platform.assign(AssignMode.MANUAL, MEMBER, TYPE);

        assertThat(platform.getAssignMode()).isEqualTo(AssignMode.MANUAL);
        assertThat(platform.getAssignToUserId()).isEmpty();
        assertThat(platform.getDefaultEnquiryTypeId()).isEqualTo(TYPE);
    }

    private static void assertRefused(Runnable change) {
        assertThatThrownBy(change::run)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }
}
