package nz.co.fernwork.crm.sales.quote;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.CustomerService;
import nz.co.fernwork.crm.sales.lead.LeadService;
import nz.co.fernwork.crm.sales.lead.QuoteLeadService;
import nz.co.fernwork.crm.sales.quote.QuoteAnswerLookup.Target;
import nz.co.fernwork.crm.sales.quote.QuoteService.QuotePdf;
import nz.co.fernwork.crm.sales.quote.dto.AnswerQuoteRequest;
import nz.co.fernwork.crm.sales.quote.dto.PublicQuoteResponse;
import nz.co.fernwork.crm.sales.quote.dto.PublicQuoteResponse.PublicBusiness;
import nz.co.fernwork.crm.sales.quote.dto.PublicQuoteResponse.PublicLine;
import nz.co.fernwork.crm.sales.spi.QuoteAnsweredListener;
import nz.co.fernwork.crm.settings.spi.QuoteLetterheadService;
import nz.co.fernwork.crm.settings.spi.QuoteLetterheadService.Letterhead;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PublicPageRateLimiter;
import nz.co.fernwork.crm.tenancy.spi.ActingMemberService;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import nz.co.fernwork.crm.tenancy.spi.TenantWorkService;
import org.springframework.stereotype.Service;

/**
 * The page a customer opens from the link of a quote, and the customer's answer (docs/adr/0010-delivery-wrap-up.md).
 * There is no session: the secret in the link decides the tenant and the quote (QuoteAnswerLookup, a reviewed
 * exception to the tenant filter), and everything after that runs in that tenant. Nothing the customer typed is logged.
 * Accepting a quote that is the newest on an open lead wins the lead as its owner (ActingMemberService); otherwise
 * the answer is only recorded.
 */
@Service
class QuoteAnswerService {

    private final QuoteAnswerLookup quoteAnswerLookup;
    private final TenantWorkService tenantWorkService;
    private final ActingMemberService actingMemberService;
    private final QuoteQueries quoteQueries;
    private final QuoteRepository quoteRepository;
    private final QuoteService quoteService;
    private final QuoteLeadService quoteLeadService;
    private final LeadService leadService;
    private final CustomerService customerService;
    private final QuoteLetterheadService quoteLetterheadService;
    private final TenantProfileService tenantProfileService;
    private final List<QuoteAnsweredListener> quoteAnsweredListeners;
    private final PublicPageRateLimiter rateLimiter;
    private final Clock clock;

    QuoteAnswerService(
            QuoteAnswerLookup quoteAnswerLookup,
            TenantWorkService tenantWorkService,
            ActingMemberService actingMemberService,
            QuoteQueries quoteQueries,
            QuoteRepository quoteRepository,
            QuoteService quoteService,
            QuoteLeadService quoteLeadService,
            LeadService leadService,
            CustomerService customerService,
            QuoteLetterheadService quoteLetterheadService,
            TenantProfileService tenantProfileService,
            List<QuoteAnsweredListener> quoteAnsweredListeners,
            PublicPageRateLimiter rateLimiter,
            Clock clock) {
        this.quoteAnswerLookup = quoteAnswerLookup;
        this.tenantWorkService = tenantWorkService;
        this.actingMemberService = actingMemberService;
        this.quoteQueries = quoteQueries;
        this.quoteRepository = quoteRepository;
        this.quoteService = quoteService;
        this.quoteLeadService = quoteLeadService;
        this.leadService = leadService;
        this.customerService = customerService;
        this.quoteLetterheadService = quoteLetterheadService;
        this.tenantProfileService = tenantProfileService;
        this.quoteAnsweredListeners = quoteAnsweredListeners;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    /** NOT_FOUND for a link that does not work, whatever the reason. */
    PublicQuoteResponse page(String token, String clientAddress) {
        Target target = find(token, clientAddress);
        return tenantWorkService.inTenant(target.tenantId(), () -> pageIn(target));
    }

    QuotePdf pdf(String token, String clientAddress) {
        Target target = find(token, clientAddress);
        return tenantWorkService.inTenant(
                target.tenantId(),
                () -> quoteService
                        .pdfForSending(target.tenantId(), target.quoteId())
                        .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND)));
    }

    /** CONFLICT when the quote cannot be answered any more (answered, past valid until, or put back by hand). */
    PublicQuoteResponse answer(String token, AnswerQuoteRequest request, String clientAddress) {
        Target target = find(token, clientAddress);
        boolean accept = request.answer() == QuoteAnswerChoice.ACCEPT;
        Optional<String> name = clean(request.name());
        if (accept && (name.isEmpty() || !request.confirmed())) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Accepting needs your name and the tick");
        }
        Plan plan = tenantWorkService.inTenant(target.tenantId(), () -> plan(target));
        if (!accept) {
            Optional<String> reason = clean(request.reason());
            tenantWorkService.inTenant(target.tenantId(), () -> {
                recordDecline(target, reason, plan);
                return Boolean.TRUE;
            });
        } else if (plan.leadOwner().isPresent()) {
            Optional<Boolean> done = actingMemberService.runAs(
                    target.tenantId(), plan.leadOwner().get(), () -> recordAccept(target, name.get(), plan, true));
            if (done.isEmpty()) {
                // The owner is no longer an active member: the answer is recorded, the lead stays open
                tenantWorkService.inTenant(target.tenantId(), () -> recordAccept(target, name.get(), plan, false));
            }
        } else {
            tenantWorkService.inTenant(target.tenantId(), () -> recordAccept(target, name.get(), plan, false));
        }
        return page(token, clientAddress);
    }

    private Target find(String token, String clientAddress) {
        Target target = quoteAnswerLookup.byToken(token).orElseThrow(() -> {
            rateLimiter.hitUnknownLink(clientAddress);
            return new CrmException(ErrorCode.NOT_FOUND);
        });
        rateLimiter.hitLink(token);
        return target;
    }

    /** Who is told, and who wins the lead: the owner of the lead, else the maker of the quote. */
    private record Plan(UUID recipient, Optional<UUID> leadOwner, Optional<UUID> leadId, Optional<UUID> projectId) {}

    private Plan plan(Target target) {
        QuoteRow row = quoteQueries.find(target.quoteId()).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!row.status().equals(QuoteStatus.SENT) || today().isAfter(row.validUntil())) {
            throw new CrmException(ErrorCode.CONFLICT, "The quote can no longer be answered");
        }
        Optional<UUID> leadId = Optional.ofNullable(row.leadId());
        Optional<UUID> leadOwner = leadId.flatMap(quoteLeadService::ownerOf);
        return new Plan(leadOwner.orElse(row.ownerId()), leadOwner, leadId, Optional.empty());
    }

    /** In a transaction of the tenant, as the lead's owner when tryWin. True once recorded. */
    private Boolean recordAccept(Target target, String name, Plan plan, boolean tryWin) {
        QuoteRow row = quoteQueries.find(target.quoteId()).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (tryWin && plan.leadId().isPresent()) {
            // The lead is locked before the quote, like everywhere else (docs/architecture.md)
            leadService.winForAcceptedQuote(
                    plan.leadId().get(),
                    row.subtotal(),
                    () -> quoteRepository.isNewestOfLead(plan.leadId().get(), row.id(), row.createdAt()));
        }
        Quote quote = lockQuote(target);
        quote.acceptOnline(name, today(), clock.instant());
        quoteRepository.flush();
        tell(plan, quote, true);
        return Boolean.TRUE;
    }

    private void recordDecline(Target target, Optional<String> reason, Plan plan) {
        Quote quote = lockQuote(target);
        quote.declineOnline(reason, today(), clock.instant());
        quoteRepository.flush();
        tell(plan, quote, false);
    }

    private Quote lockQuote(Target target) {
        return quoteRepository
                .findAndLockById(target.quoteId())
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    /** Runs in the caller's transaction; the listeners require one. */
    void tell(Plan plan, Quote quote, boolean accepted) {
        Optional<UUID> lead = quote.getLeadId();
        UUID record = lead.or(quote::getProjectId).orElseThrow();
        quoteAnsweredListeners.forEach(
                listener -> listener.quoteAnswered(plan.recipient(), accepted, lead.isPresent(), record));
    }

    private LocalDate today() {
        return LocalDate.now(
                clock.withZone(ZoneId.of(tenantProfileService.current().timeZone())));
    }

    private PublicQuoteResponse pageIn(Target target) {
        QuoteRow row = quoteQueries.find(target.quoteId()).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        String customerName = customerService
                .nameIn(target.tenantId(), row.customerId())
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        Letterhead letterhead = quoteLetterheadService.current();
        boolean expired = today().isAfter(row.validUntil());
        return new PublicQuoteResponse(
                new PublicBusiness(
                        letterhead.name(),
                        letterhead.address(),
                        letterhead.phone(),
                        letterhead.email(),
                        letterhead.website(),
                        letterhead.gstNumber()),
                row.number(),
                row.title(),
                customerName,
                row.status(),
                row.issueDate(),
                row.validUntil(),
                expired,
                row.status() == QuoteStatus.SENT && !expired,
                letterhead.currency(),
                row.gstRate(),
                row.subtotal(),
                row.gst(),
                row.total(),
                Optional.ofNullable(row.note()),
                letterhead.quoteTerms(),
                quoteQueries.lines(row.id()).stream()
                        .map(line ->
                                new PublicLine(line.description(), line.quantity(), line.unitPrice(), line.lineTotal()))
                        .toList(),
                Optional.ofNullable(row.answeredAt()));
    }

    private static Optional<String> clean(Optional<String> value) {
        return value == null ? Optional.empty() : value.map(String::strip).filter(text -> !text.isEmpty());
    }
}
