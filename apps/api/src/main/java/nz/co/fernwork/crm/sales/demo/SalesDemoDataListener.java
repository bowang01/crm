package nz.co.fernwork.crm.sales.demo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.CustomerService;
import nz.co.fernwork.crm.sales.customer.dto.CreateCustomerRequest;
import nz.co.fernwork.crm.sales.lead.LeadService;
import nz.co.fernwork.crm.sales.lead.dto.ChangeLeadStageRequest;
import nz.co.fernwork.crm.sales.lead.dto.CreateLeadRequest;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse;
import nz.co.fernwork.crm.sales.lead.dto.WinLeadRequest;
import nz.co.fernwork.crm.sales.project.ProjectService;
import nz.co.fernwork.crm.sales.project.dto.ChangeProjectStageRequest;
import nz.co.fernwork.crm.sales.quote.QuoteService;
import nz.co.fernwork.crm.sales.quote.QuoteStatus;
import nz.co.fernwork.crm.sales.quote.dto.ChangeQuoteStatusRequest;
import nz.co.fernwork.crm.sales.quote.dto.CreateQuoteRequest;
import nz.co.fernwork.crm.sales.quote.dto.QuoteResponse;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LeadOutcome;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LinkedLeadStage;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LinkedProjectStage;
import nz.co.fernwork.crm.tenancy.spi.DemoData;
import nz.co.fernwork.crm.tenancy.spi.DemoDataListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The demo business's customers, leads at every stage, quotes and won projects (docs/adr/0024), written through the
 * sales services, so numbering, GST, stage history and winning work as for a member. Every person is invented: the
 * names are common first and last names put together, the emails are under example.com and the phone numbers start
 * with 0 after the area code, which no real number does.
 */
@Component
@Order(20)
class SalesDemoDataListener implements DemoDataListener {

    /** How far a lead gets; the list below makes 48 leads. */
    enum Target {
        NEW,
        CONTACTED,
        QUOTED,
        NEGOTIATION,
        WON,
        LOST,
        DISQUALIFIED
    }

    private static final List<Target> TARGETS = List.of(
            Target.NEW,
            Target.WON,
            Target.QUOTED,
            Target.CONTACTED,
            Target.NEGOTIATION,
            Target.WON,
            Target.QUOTED,
            Target.LOST,
            Target.NEW,
            Target.CONTACTED,
            Target.WON,
            Target.QUOTED,
            Target.DISQUALIFIED,
            Target.NEGOTIATION,
            Target.WON,
            Target.NEW,
            Target.QUOTED,
            Target.CONTACTED,
            Target.WON,
            Target.LOST,
            Target.QUOTED,
            Target.NEW,
            Target.WON,
            Target.CONTACTED,
            Target.NEGOTIATION,
            Target.QUOTED,
            Target.WON,
            Target.DISQUALIFIED,
            Target.NEW,
            Target.LOST,
            Target.WON,
            Target.CONTACTED,
            Target.QUOTED,
            Target.NEGOTIATION,
            Target.WON,
            Target.NEW,
            Target.QUOTED,
            Target.LOST,
            Target.WON,
            Target.CONTACTED,
            Target.DISQUALIFIED,
            Target.NEGOTIATION,
            Target.WON,
            Target.NEW,
            Target.QUOTED,
            Target.LOST,
            Target.WON,
            Target.CONTACTED);

    private static final List<String> FIRST_NAMES = List.of(
            "Sarah", "Michael", "Emma", "Daniel", "Olivia", "James", "Aroha", "Sam", "Grace", "Tom", "Hannah", "Ravi",
            "Chloe", "Nikau", "Sophie", "Jack", "Mei", "Lucas", "Anna", "Tama");
    private static final List<String> LAST_NAMES = List.of(
            "Thompson",
            "Walker",
            "Clarke",
            "Wilson",
            "Patel",
            "Harris",
            "Ngata",
            "Robinson",
            "Young",
            "King",
            "Wright",
            "Li",
            "Campbell",
            "Stewart",
            "Hughes",
            "Moore",
            "Fraser",
            "Singh",
            "Kelly",
            "Brown");
    private static final List<String> HAMILTON_SUBURBS =
            List.of("Hamilton East", "Rototuna", "Chartwell", "Hillcrest", "Flagstaff", "Te Rapa", "Claudelands");
    private static final List<String> AUCKLAND_SUBURBS =
            List.of("Ponsonby", "Remuera", "Takapuna", "Mt Eden", "Howick", "Henderson", "Onehunga");

    /** A job the business quotes for: its name, enquiry type and quote lines (description, quantity, unit price). */
    private record Job(String name, String enquiryType, List<Line> lines) {}

    private record Line(String description, String quantity, String unitPrice) {}

    private static final List<Job> JOBS = List.of(
            new Job(
                    "Kitchen renovation",
                    "Installation",
                    List.of(
                            new Line("Remove the existing kitchen", "1", "1850.00"),
                            new Line("Cabinetry, supply and install", "1", "14200.00"),
                            new Line("Engineered stone benchtop (m)", "6.2", "640.00"),
                            new Line("Plumbing and electrical connections", "1", "2350.00"))),
            new Job(
                    "Bathroom refit",
                    "Installation",
                    List.of(
                            new Line("Strip out and waterproofing", "1", "3200.00"),
                            new Line("Tiling, floor and walls (m²)", "24", "145.00"),
                            new Line("Vanity, toilet and shower, supply and fit", "1", "6400.00"))),
            new Job(
                    "Deck and pergola",
                    "Installation",
                    List.of(
                            new Line("Kwila decking (m²)", "32", "285.00"),
                            new Line("Pergola frame, H4 treated pine", "1", "4800.00"),
                            new Line("Labour (hours)", "40", "78.00"))),
            new Job(
                    "Roof repair after storm",
                    "Repair",
                    List.of(
                            new Line("Replace damaged roofing iron (m²)", "18", "96.00"),
                            new Line("Flashings and fixings", "1", "640.00"),
                            new Line("Scaffold hire (week)", "1", "1150.00"))),
            new Job(
                    "Weathertightness repair",
                    "Repair",
                    List.of(
                            new Line("Investigate and remove cladding", "1", "2400.00"),
                            new Line("Replace framing and building wrap", "1", "5600.00"),
                            new Line("Reclad and paint", "1", "7200.00"))),
            new Job(
                    "Fence replacement",
                    "Installation",
                    List.of(
                            new Line("Remove the old fence (m)", "28", "22.00"),
                            new Line("Paling fence, 1.8 m (m)", "28", "165.00"))),
            new Job(
                    "Garage conversion",
                    "Installation",
                    List.of(
                            new Line("Framing, insulation and lining", "1", "12800.00"),
                            new Line("Window and door", "1", "4300.00"),
                            new Line("Electrical", "1", "2900.00"),
                            new Line("Building consent and drawings", "1", "3100.00"))),
            new Job(
                    "Window and door replacement",
                    "Installation",
                    List.of(
                            new Line("Double-glazed aluminium windows", "6", "1450.00"),
                            new Line("Ranch slider", "1", "3600.00"),
                            new Line("Installation and making good", "1", "2800.00"))),
            new Job(
                    "Gutter clean and roof check",
                    "Maintenance",
                    List.of(
                            new Line("Clean gutters and downpipes", "1", "340.00"),
                            new Line("Roof inspection with photos", "1", "180.00"))),
            new Job(
                    "Exterior repaint",
                    "Maintenance",
                    List.of(
                            new Line("Wash, prepare and prime (m²)", "180", "18.00"),
                            new Line("Two top coats (m²)", "180", "24.00"),
                            new Line("Scaffold hire (week)", "2", "1150.00"))),
            new Job(
                    "Laundry upgrade",
                    "Installation",
                    List.of(new Line("Cabinetry and tub", "1", "3900.00"), new Line("Plumbing", "1", "980.00"))),
            new Job(
                    "Retaining wall",
                    "Installation",
                    List.of(
                            new Line("Timber pole retaining wall (m)", "14", "620.00"),
                            new Line("Drainage and backfill", "1", "1650.00"))),
            new Job(
                    "Ceiling insulation top-up",
                    "Installation",
                    List.of(new Line("Glasswool ceiling insulation (m²)", "110", "32.00"))),
            new Job(
                    "Ensuite addition",
                    "Installation",
                    List.of(
                            new Line("Framing and lining", "1", "8400.00"),
                            new Line("Waterproofing and tiling", "1", "6100.00"),
                            new Line("Fixtures, supply and fit", "1", "5200.00"),
                            new Line("Plumbing and drainage", "1", "4600.00"))),
            new Job(
                    "Leaking shower repair",
                    "Repair",
                    List.of(
                            new Line("Remove tiles and find the leak", "1", "950.00"),
                            new Line("Waterproof, retile and seal", "1", "2650.00"))),
            new Job(
                    "Rotten weatherboard repair",
                    "Repair",
                    List.of(
                            new Line("Replace weatherboards (m)", "36", "48.00"),
                            new Line("Prime and paint to match", "1", "780.00"))));

    private static final List<String> LOST_REASONS =
            List.of("Went with another builder", "Budget on hold until next year", "Chose a cheaper quote");

    private final CustomerService customerService;
    private final LeadService leadService;
    private final QuoteService quoteService;
    private final ProjectService projectService;
    private final SettingsLinkService settingsLinkService;

    SalesDemoDataListener(
            CustomerService customerService,
            LeadService leadService,
            QuoteService quoteService,
            ProjectService projectService,
            SettingsLinkService settingsLinkService) {
        this.customerService = customerService;
        this.leadService = leadService;
        this.quoteService = quoteService;
        this.projectService = projectService;
        this.settingsLinkService = settingsLinkService;
    }

    @Override
    public void makeDemoData(DemoData data) {
        List<UUID> workers = data.ids(DemoData.WORKER);
        List<UUID> sources = data.ids(DemoData.SOURCES);
        List<LinkedLeadStage> stages = settingsLinkService.lockLeadStages().stream()
                .sorted(Comparator.comparingInt(LinkedLeadStage::position))
                .toList();
        List<LinkedLeadStage> open =
                stages.stream().filter(stage -> stage.outcome().isEmpty()).toList();
        List<LinkedProjectStage> projectStages = settingsLinkService.lockProjectStages().stream()
                .sorted(Comparator.comparingInt(LinkedProjectStage::position))
                .toList();

        int customers = 40;
        List<UUID> customerIds = new ArrayList<>();
        for (int i = 0; i < customers; i++) {
            UUID owner = workers.get(i % workers.size());
            customerIds.add(createCustomer(data, i, owner, sources));
        }

        int won = 0;
        for (int i = 0; i < TARGETS.size(); i++) {
            Target target = TARGETS.get(i);
            int customer = i % customers;
            UUID owner = workers.get(customer % workers.size());
            Job job = JOBS.get(i % JOBS.size());
            LeadResponse lead = leadService.create(new CreateLeadRequest(
                    job.name(),
                    Optional.of(data.id(DemoData.ENQUIRY_TYPE + job.enquiryType())),
                    Optional.of(description(job)),
                    Optional.of(address(i)),
                    Optional.of(data.day(20 + (i * 7) % 70)),
                    Optional.of(data.day(5 + (i * 3) % 40)),
                    Optional.of(customerIds.get(customer)),
                    Optional.empty(),
                    Optional.of(sources.get(i % sources.size())),
                    Optional.empty(),
                    owner,
                    Optional.empty(),
                    Optional.empty()));
            UUID leadId = lead.id();
            DemoData.Contact person = data.contactOf(customerIds.get(customer)).orElseThrow();
            data.contact(leadId, new DemoData.Contact(person.name(), person.email(), job.name()));
            if (target == Target.NEW) {
                data.add(DemoData.OPEN_LEAD, leadId, owner);
                continue;
            }
            moveTo(leadId, open.get(1).id(), Optional.empty());
            if (target == Target.CONTACTED) {
                data.add(DemoData.OPEN_LEAD, leadId, owner);
                continue;
            }
            if (target == Target.DISQUALIFIED) {
                moveTo(leadId, outcome(stages, LeadOutcome.DISQUALIFIED), Optional.of("Outside our service area"));
                continue;
            }
            // Sending the first quote moves the lead on to the first stage that needs one
            QuoteResponse quote = quote(data, leadId, job, i);
            if (target == Target.NEGOTIATION) {
                nextOpenStage(leadId, open).ifPresent(stage -> moveTo(leadId, stage, Optional.empty()));
            }
            if (target == Target.QUOTED || target == Target.NEGOTIATION) {
                data.add(DemoData.OPEN_LEAD, leadId, owner);
                continue;
            }
            if (target == Target.LOST) {
                quoteService.changeStatus(
                        quote.id(), new ChangeQuoteStatusRequest(QuoteStatus.DECLINED, quote.version()));
                moveTo(leadId, outcome(stages, LeadOutcome.LOST), Optional.of(data.pick(LOST_REASONS)));
                continue;
            }
            QuoteResponse accepted = quoteService.changeStatus(
                    quote.id(), new ChangeQuoteStatusRequest(QuoteStatus.ACCEPTED, quote.version()));
            LeadResponse wonLead = leadService.win(
                    leadId,
                    new WinLeadRequest(
                            job.name() + " – " + lead.personName(),
                            accepted.subtotalExclGst(),
                            Optional.of(data.day(14 + (won * 9) % 80)),
                            leadService.get(leadId).version()));
            UUID projectId = wonLead.project().orElseThrow().id();
            moveProject(projectId, projectStages, won);
            data.add(DemoData.WON_PROJECT, projectId, owner);
            data.contact(projectId, new DemoData.Contact(person.name(), person.email(), job.name()));
            data.add(DemoData.WON_QUOTE, accepted.id());
            won++;
        }
    }

    private UUID createCustomer(DemoData data, int i, UUID owner, List<UUID> sources) {
        String first = FIRST_NAMES.get(i % FIRST_NAMES.size());
        String last = LAST_NAMES.get((i * 7 + i / FIRST_NAMES.size()) % LAST_NAMES.size());
        boolean auckland = i % 3 == 2;
        List<String> suburbs = auckland ? AUCKLAND_SUBURBS : HAMILTON_SUBURBS;
        String email = first.toLowerCase() + "." + last.toLowerCase() + i + "@example.com";
        UUID id = customerService
                .create(new CreateCustomerRequest(
                        first + " " + last,
                        i % 5 == 4 ? Optional.of(last + " Property Ltd") : Optional.empty(),
                        Optional.empty(),
                        Optional.of((auckland ? "09" : "07") + " 000 " + String.format("%04d", 100 + i)),
                        Optional.of(email),
                        Optional.of((10 + i * 3) + " Example Road"),
                        Optional.empty(),
                        Optional.of(suburbs.get(i % suburbs.size())),
                        Optional.of(auckland ? "Auckland" : "Hamilton"),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(sources.get(i % sources.size())),
                        Optional.empty(),
                        Optional.of(owner)))
                .id();
        data.add(DemoData.CUSTOMER, id, owner);
        data.contact(id, new DemoData.Contact(first + " " + last, email, ""));
        return id;
    }

    private QuoteResponse quote(DemoData data, UUID leadId, Job job, int i) {
        List<CreateQuoteRequest.QuoteLineRequest> lines = job.lines().stream()
                .map(line -> new CreateQuoteRequest.QuoteLineRequest(
                        Optional.empty(),
                        line.description(),
                        new BigDecimal(line.quantity()),
                        // Each job's price changes a little from one lead to the next
                        new BigDecimal(line.unitPrice())
                                .multiply(BigDecimal.valueOf(90 + (i * 13) % 25))
                                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)))
                .toList();
        return quoteService.create(new CreateQuoteRequest(
                leadId,
                job.name(),
                data.day(30),
                Optional.of("Price includes materials, labour and removing all rubbish from site."),
                lines));
    }

    private void moveTo(UUID leadId, UUID stageId, Optional<String> reason) {
        leadService.changeStage(
                leadId,
                new ChangeLeadStageRequest(
                        stageId, reason, leadService.get(leadId).version()));
    }

    /** The open stage after the lead's current one, if there is one. */
    private Optional<UUID> nextOpenStage(UUID leadId, List<LinkedLeadStage> open) {
        UUID current = leadService.get(leadId).stage().id();
        for (int i = 0; i < open.size() - 1; i++) {
            if (open.get(i).id().equals(current)) {
                return Optional.of(open.get(i + 1).id());
            }
        }
        return Optional.empty();
    }

    private static UUID outcome(List<LinkedLeadStage> stages, LeadOutcome outcome) {
        return stages.stream()
                .filter(stage -> stage.outcome().equals(Optional.of(outcome)))
                .findFirst()
                .orElseThrow()
                .id();
    }

    /** Some won projects are under way and a few are done; the rest stay planned. */
    private void moveProject(UUID projectId, List<LinkedProjectStage> stages, int won) {
        Optional<LinkedProjectStage> stage = switch (won % 4) {
            case 1, 2 -> stages.stream().filter(s -> !s.completed()).skip(1).findFirst();
            case 3 -> stages.stream().filter(LinkedProjectStage::completed).findFirst();
            default -> Optional.empty();
        };
        stage.ifPresent(target -> projectService.changeStage(
                projectId,
                new ChangeProjectStageRequest(
                        target.id(), projectService.get(projectId).version())));
    }

    private static String description(Job job) {
        return "Customer would like a price for: " + job.name().toLowerCase()
                + ". Site visit done and measurements taken.";
    }

    private static String address(int i) {
        return (10 + i * 3) + " Example Road";
    }
}
