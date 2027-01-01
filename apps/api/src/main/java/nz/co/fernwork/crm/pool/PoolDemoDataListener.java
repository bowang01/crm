package nz.co.fernwork.crm.pool;

import java.util.List;
import nz.co.fernwork.crm.pool.dto.PublicEnquiryRequest;
import nz.co.fernwork.crm.tenancy.spi.DemoData;
import nz.co.fernwork.crm.tenancy.spi.DemoDataListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Website enquiries waiting in the pool of the demo business (docs/adr/0024), so a visitor can claim one. The people
 * are invented, with addresses under example.com.
 */
@Component
@Order(40)
class PoolDemoDataListener implements DemoDataListener {

    private record Enquiry(String name, String email, String phone, String type, String detail, String message) {}

    private static final List<Enquiry> ENQUIRIES = List.of(
            new Enquiry(
                    "Kate Morrison",
                    "kate.morrison@example.com",
                    "07 000 0201",
                    "Repair",
                    "Leaking skylight",
                    "Our skylight leaks every time it rains hard. Could someone come and have a look this week?"),
            new Enquiry(
                    "Hemi Walker",
                    "hemi.walker@example.com",
                    "",
                    "Installation",
                    "New carport",
                    "Looking for a price on a double carport beside the house. Happy to send photos."),
            new Enquiry(
                    "Priscilla Tan",
                    "",
                    "09 000 0202",
                    "Quote request",
                    "Kitchen and dining reno",
                    "We have plans from our designer and need a builder's quote by the end of the month."),
            new Enquiry(
                    "Connor Fitzgerald",
                    "connor.fitzgerald@example.com",
                    "07 000 0203",
                    "Maintenance",
                    "Rental property tidy-up",
                    "Two rentals need small repairs and a repaint between tenants."),
            new Enquiry(
                    "Leilani Fonoti",
                    "leilani.fonoti@example.com",
                    "",
                    "Installation",
                    "Deck extension",
                    "Would like to extend our deck by about 15 square metres."));

    private final PoolIntakeService poolIntakeService;

    PoolDemoDataListener(PoolIntakeService poolIntakeService) {
        this.poolIntakeService = poolIntakeService;
    }

    @Override
    public void makeDemoData(DemoData data) {
        var website = data.id(DemoData.SOURCE + "Website");
        for (Enquiry enquiry : ENQUIRIES) {
            poolIntakeService.storeDemoEnquiry(
                    website,
                    new PublicEnquiryRequest(
                            enquiry.name(),
                            enquiry.email(),
                            enquiry.phone(),
                            null,
                            enquiry.message(),
                            enquiry.type(),
                            enquiry.detail(),
                            null,
                            true,
                            false));
        }
    }
}
