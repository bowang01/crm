package nz.co.fernwork.crm.sales.lead;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import nz.co.fernwork.crm.sales.lead.dto.LeadSummaryResponse;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The lead figures of the home page. "Today" and "this month" follow the time zone of the tenant. */
@Service
public class LeadSummaryService {

    private final LeadQueries leadQueries;
    private final TenantProfileService tenantProfileService;
    private final CurrentUser currentUser;
    private final Clock clock;

    LeadSummaryService(
            LeadQueries leadQueries, TenantProfileService tenantProfileService, CurrentUser currentUser, Clock clock) {
        this.leadQueries = leadQueries;
        this.tenantProfileService = tenantProfileService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public LeadSummaryResponse get() {
        currentUser.requireMember();
        ZoneId zone = ZoneId.of(tenantProfileService.current().timeZone());
        LocalDate today = LocalDate.now(clock.withZone(zone));
        return leadQueries.summary(today.withDayOfMonth(1).atStartOfDay(zone).toInstant(), today);
    }
}
