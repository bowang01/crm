package nz.co.fernwork.crm.tenancy.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Makes the demo business at start when the demo is on and the business is missing (docs/adr/0024). */
@Component
class DemoBusinessBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoBusinessBootstrap.class);

    private final DemoBusinessService demoBusinessService;

    DemoBusinessBootstrap(DemoBusinessService demoBusinessService) {
        this.demoBusinessService = demoBusinessService;
    }

    @Override
    public void run(ApplicationArguments args) {
        // A demo that cannot be made must not stop the CRM from starting; the nightly reset tries again
        try {
            demoBusinessService.ensureBusiness();
        } catch (RuntimeException e) {
            log.error("The demo business could not be made", e);
        }
    }
}
