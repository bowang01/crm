package nz.co.fernwork.crm.sales.quote;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.CustomerService;
import nz.co.fernwork.crm.sales.lead.QuoteLeadService;
import nz.co.fernwork.crm.sales.lead.QuoteLeadService.QuotedLead;
import nz.co.fernwork.crm.sales.quote.dto.ChangeQuoteStatusRequest;
import nz.co.fernwork.crm.sales.quote.dto.CreateQuoteRequest;
import nz.co.fernwork.crm.sales.quote.dto.CreateQuoteRequest.QuoteLineRequest;
import nz.co.fernwork.crm.sales.quote.dto.QuoteListItemResponse;
import nz.co.fernwork.crm.sales.quote.dto.QuoteResponse;
import nz.co.fernwork.crm.sales.quote.dto.QuoteResponse.QuoteCustomerResponse;
import nz.co.fernwork.crm.sales.quote.dto.QuoteResponse.QuoteLeadResponse;
import nz.co.fernwork.crm.settings.spi.QuoteLetterheadService;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.QuoteNumber;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends quotes on leads and records the customer's answer (docs/domain-model.md, "Quotes"). A quote follows
 * its lead: whoever may open the lead sees its quotes, and whoever made a quote keeps seeing it. Locks follow
 * docs/architecture.md: the customer, the lead, the lead stages, the services, then tenant_settings.
 */
@Service
public class QuoteService {

    private final QuoteRepository quoteRepository;
    private final QuoteLineRepository quoteLineRepository;
    private final QuoteQueries quoteQueries;
    private final QuoteLeadService quoteLeadService;
    private final CustomerService customerService;
    private final SettingsLinkService settingsLinkService;
    private final TenantProfileService tenantProfileService;
    private final QuoteLetterheadService quoteLetterheadService;
    private final QuotePdfWriter quotePdfWriter;
    private final CurrentUser currentUser;
    private final Clock clock;

    QuoteService(
            QuoteRepository quoteRepository,
            QuoteLineRepository quoteLineRepository,
            QuoteQueries quoteQueries,
            QuoteLeadService quoteLeadService,
            CustomerService customerService,
            SettingsLinkService settingsLinkService,
            TenantProfileService tenantProfileService,
            QuoteLetterheadService quoteLetterheadService,
            QuotePdfWriter quotePdfWriter,
            CurrentUser currentUser,
            Clock clock) {
        this.quoteRepository = quoteRepository;
        this.quoteLineRepository = quoteLineRepository;
        this.quoteQueries = quoteQueries;
        this.quoteLeadService = quoteLeadService;
        this.customerService = customerService;
        this.settingsLinkService = settingsLinkService;
        this.tenantProfileService = tenantProfileService;
        this.quoteLetterheadService = quoteLetterheadService;
        this.quotePdfWriter = quotePdfWriter;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** The quotes of a lead the member may open, newest first. */
    @Transactional(readOnly = true)
    public PageResponse<QuoteListItemResponse> listForLead(UUID leadId, PageParams page) {
        currentUser.requireMember();
        quoteLeadService.find(leadId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return quoteQueries.listForLead(leadId, page);
    }

    @Transactional(readOnly = true)
    public QuoteResponse get(UUID id) {
        CurrentMember member = currentUser.requireMember();
        return response(findVisible(id, member));
    }

    /** The quote as a PDF (ADR 0004), for whoever may see the quote; the business details are the current ones. */
    @Transactional(readOnly = true)
    public QuotePdf pdf(UUID id) {
        QuoteResponse quote = get(id);
        byte[] content = quotePdfWriter.write(
                quote, quote.customer().map(QuoteCustomerResponse::name), quoteLetterheadService.current());
        return new QuotePdf(quote.number(), content);
    }

    /**
     * The quote as a PDF for a background job that sends it by email: there is no member, so no access check
     * (messaging checked it when the email was written); the tenant condition still applies.
     */
    @Transactional(readOnly = true)
    public Optional<QuotePdf> pdfForSending(UUID tenantId, UUID id) {
        return quoteQueries.find(id).map(row -> {
            QuoteResponse quote = new QuoteResponse(
                    row.id(),
                    row.number(),
                    row.title(),
                    row.status(),
                    row.issueDate(),
                    row.validUntil(),
                    row.gstRate(),
                    row.subtotal(),
                    row.gst(),
                    row.total(),
                    Optional.ofNullable(row.note()),
                    new QuoteLeadResponse(row.leadId(), row.title(), false),
                    customerService
                            .nameIn(tenantId, row.customerId())
                            .map(name -> new QuoteCustomerResponse(row.customerId(), name, false)),
                    QuoteQueries.owner(row),
                    quoteQueries.lines(row.id()),
                    row.createdAt(),
                    row.version(),
                    row.answerToken(),
                    Optional.ofNullable(row.answeredAt()),
                    Optional.ofNullable(row.answeredByName()),
                    Optional.ofNullable(row.answerNote()));
            byte[] content = quotePdfWriter.write(
                    quote, quote.customer().map(QuoteCustomerResponse::name), quoteLetterheadService.current());
            return new QuotePdf(quote.number(), content);
        });
    }

    /** A quote PDF with the number its file is named after. */
    public record QuotePdf(String number, byte[] content) {}

    /**
     * Sends a quote on an open lead: takes the next free number and the tenant's GST rate, snapshots the
     * lines, sets the lead's amount to the total excluding GST and may move the lead to the first stage
     * that needs a quote.
     */
    @Transactional
    public QuoteResponse create(CreateQuoteRequest request) {
        CurrentMember member = currentUser.requireMember();
        List<QuoteLineRequest> lines = request.lines();
        List<QuoteAmounts.Line> amountLines = lines.stream()
                .map(line -> new QuoteAmounts.Line(line.quantity(), line.unitPrice()))
                .toList();
        // Checked before any lock, so a bad request never holds the tenant_settings row
        LocalDate today = LocalDate.now(
                clock.withZone(ZoneId.of(tenantProfileService.current().timeZone())));
        Quote.checkValidUntil(today, request.validUntil());
        QuoteAmounts.calculate(amountLines, QuoteAmounts.gstRate(true));
        QuotedLead lead = quoteLeadService.lockForQuote(request.leadId());
        lockServices(lines);
        QuoteNumber number =
                settingsLinkService.takeQuoteNumber(taken -> quoteRepository.existsNumber(member.tenantId(), taken));
        QuoteAmounts amounts = QuoteAmounts.calculate(amountLines, QuoteAmounts.gstRate(number.gstRegistered()));
        Quote quote = quoteRepository.save(Quote.sentForLead(
                lead.customerId(),
                lead.id(),
                number.number(),
                request.title().strip(),
                today,
                request.validUntil(),
                QuoteAmounts.gstRate(number.gstRegistered()),
                amounts,
                clean(request.note()),
                member.userId(),
                member.teamId()));
        for (int i = 0; i < lines.size(); i++) {
            QuoteLineRequest line = lines.get(i);
            quoteLineRepository.save(new QuoteLine(
                    quote.getId(),
                    Objects.requireNonNullElse(line.serviceId(), Optional.empty()),
                    i + 1,
                    line.description().strip(),
                    line.quantity(),
                    line.unitPrice(),
                    amounts.lineTotals().get(i)));
        }
        quoteLeadService.takeQuote(lead.id(), amounts.subtotal());
        quoteRepository.flush();
        return get(quote.getId());
    }

    /**
     * Records the customer's answer by hand; a wrong answer can be changed back. Only members who may open
     * the lead answer for it: the maker of a quote whose lead moved out of their scope only reads it.
     */
    @Transactional
    public QuoteResponse changeStatus(UUID id, ChangeQuoteStatusRequest request) {
        CurrentMember member = currentUser.requireMember();
        if (findVisible(id, member).lead().isEmpty()) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        Quote quote = quoteRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        quote.checkVersion(request.version());
        quote.changeStatus(request.status());
        quoteRepository.flush();
        return get(id);
    }

    /** The services that lines link to, locked for share; each must be a shown service of the tenant. */
    private void lockServices(List<QuoteLineRequest> lines) {
        Set<UUID> ids = new LinkedHashSet<>();
        lines.forEach(line -> Objects.requireNonNullElse(line.serviceId(), Optional.<UUID>empty())
                .ifPresent(ids::add));
        Map<UUID, Boolean> shown = settingsLinkService.lockServices(ids);
        if (ids.stream().anyMatch(serviceId -> !shown.getOrDefault(serviceId, false))) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Not a shown service of the tenant");
        }
    }

    /** A quote the member may see, with its lead when they may open that lead. */
    private record VisibleQuote(QuoteRow row, Optional<QuotedLead> lead) {}

    /** NOT_FOUND unless the member made the quote or may open its lead. */
    private VisibleQuote findVisible(UUID id, CurrentMember member) {
        QuoteRow row = quoteQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        Optional<QuotedLead> lead = quoteLeadService.find(row.leadId());
        if (lead.isEmpty() && !row.ownerId().equals(member.userId())) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        return new VisibleQuote(row, lead);
    }

    private QuoteResponse response(VisibleQuote visible) {
        QuoteRow row = visible.row();
        Optional<QuotedLead> lead = visible.lead();
        Optional<QuoteCustomerResponse> customer = customerService
                .linkOfLead(row.customerId())
                .map(link -> new QuoteCustomerResponse(link.id(), link.name(), link.mayOpen()));
        return new QuoteResponse(
                row.id(),
                row.number(),
                row.title(),
                row.status(),
                row.issueDate(),
                row.validUntil(),
                row.gstRate(),
                row.subtotal(),
                row.gst(),
                row.total(),
                Optional.ofNullable(row.note()),
                new QuoteLeadResponse(row.leadId(), lead.map(QuotedLead::name).orElse(row.title()), lead.isPresent()),
                customer,
                QuoteQueries.owner(row),
                quoteQueries.lines(row.id()),
                row.createdAt(),
                row.version(),
                row.answerToken(),
                Optional.ofNullable(row.answeredAt()),
                Optional.ofNullable(row.answeredByName()),
                Optional.ofNullable(row.answerNote()));
    }

    /** Stripped; blank or left out is empty. */
    private static Optional<String> clean(Optional<String> value) {
        return Objects.requireNonNullElse(value, Optional.<String>empty())
                .map(String::strip)
                .filter(text -> !text.isEmpty());
    }
}
