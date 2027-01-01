package nz.co.fernwork.crm.tenancy.demo;

import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.annotations.Recurring;
import org.springframework.stereotype.Component;

/** Makes the demo business again every night at 3:00 New Zealand time (docs/adr/0024); nothing while it is off. */
@Component
public class DemoResetJob {

    private final DemoBusinessService demoBusinessService;

    DemoResetJob(DemoBusinessService demoBusinessService) {
        this.demoBusinessService = demoBusinessService;
    }

    @Recurring(id = "demo-reset", cron = "0 3 * * *", zoneId = "Pacific/Auckland")
    @Job(name = "Make the demo business again", retries = 1)
    public void reset() {
        demoBusinessService.reset();
    }
}
