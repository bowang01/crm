package nz.co.fernwork.crm.invoicing.invoice;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import nz.co.fernwork.crm.activities.spi.InvoiceNotificationService;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService.Access;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceFormService.Lists;
import nz.co.fernwork.crm.invoicing.invoice.dto.ChangeInvoiceStatusRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoicePaymentFormResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoicePaymentFormResponse.InvoicePaymentAccount;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.RecordInvoicePaymentRequest;
import nz.co.fernwork.crm.invoicing.provider.XeroClient;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.PaymentDraft;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.XeroInvoice;
import nz.co.fernwork.crm.invoicing.provider.XeroException;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Moves invoices through Xero's statuses and records payments (docs/adr/0009, "Statuses and payments"). Xero is
 * the source of truth, so each change first asks Xero how the invoice stands, refuses when that is not what the
 * member saw, changes it in Xero, and only then saves what Xero has. No transaction is open while Xero is asked.
 */
@Service
class InvoiceActionService {

    private final InvoiceRepository invoiceRepository;
    private final InvoiceFormService invoiceFormService;
    private final InvoiceAccess invoiceAccess;
    private final OwnInvoiceService ownInvoiceService;
    private final XeroRequests xeroRequests;
    private final XeroClient xeroClient;
    private final InvoiceNotificationService invoiceNotificationService;
    private final XeroInvoiceCopier xeroInvoiceCopier;
    private final AuditLogService auditLogService;
    private final TenantProfileService tenantProfileService;
    private final CurrentUser currentUser;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    InvoiceActionService(
            InvoiceRepository invoiceRepository,
            InvoiceFormService invoiceFormService,
            InvoiceAccess invoiceAccess,
            OwnInvoiceService ownInvoiceService,
            XeroRequests xeroRequests,
            XeroClient xeroClient,
            InvoiceNotificationService invoiceNotificationService,
            XeroInvoiceCopier xeroInvoiceCopier,
            AuditLogService auditLogService,
            TenantProfileService tenantProfileService,
            CurrentUser currentUser,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.invoiceRepository = invoiceRepository;
        this.invoiceFormService = invoiceFormService;
        this.invoiceAccess = invoiceAccess;
        this.ownInvoiceService = ownInvoiceService;
        this.xeroRequests = xeroRequests;
        this.xeroClient = xeroClient;
        this.invoiceNotificationService = invoiceNotificationService;
        this.xeroInvoiceCopier = xeroInvoiceCopier;
        this.auditLogService = auditLogService;
        this.tenantProfileService = tenantProfileService;
        this.currentUser = currentUser;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    InvoiceResponse changeStatus(UUID id, ChangeInvoiceStatusRequest request) {
        CurrentMember member = currentUser.require(Permission.CREATE_INVOICES);
        InvoiceStatus from = request.from();
        InvoiceStatus to = request.to();
        if (!from.mayBecome(to)) {
            throw new CrmException(ErrorCode.CONFLICT, "An invoice cannot go from " + from + " to " + to);
        }
        if (own(id)) {
            return transactionTemplate.execute(status -> ownInvoiceService.changeStatus(id, request));
        }
        return claimed(id, claim -> {
            Seen live = live(claim.xeroId());
            boolean sameTotal = live.invoice().total().compareTo(request.totalInclGst()) == 0;
            if (live.invoice().is(to.name()) && sameTotal) {
                // Sent twice, or somebody did the same in Xero
                return save(id, live, member, () -> {});
            }
            if (!live.invoice().is(from.name()) || !sameTotal) {
                throw changed(id, live, member);
            }
            if (to == InvoiceStatus.VOIDED && !live.invoice().unpaid()) {
                throw new CrmException(ErrorCode.INVOICE_HAS_PAYMENTS);
            }
            Seen after = change(
                    id,
                    member,
                    new Seen(live.invoice().withStatus(to.name()), live.asked()),
                    now -> now.is(to.name()),
                    access -> xeroClient.changeInvoiceStatus(
                            access.token(), access.xeroTenantId(), claim.xeroId(), to.name()));
            return save(
                    id,
                    after,
                    member,
                    () -> auditLogService.recordInvoiceStatus(member.userId(), id, from.name(), to.name()));
        });
    }

    /** refresh reads the bank accounts anew; so does a list without any, as one may just have been added. */
    InvoicePaymentFormResponse paymentForm(UUID id, boolean refresh) {
        currentUser.require(Permission.RECORD_PAYMENTS);
        if (own(id)) {
            return new InvoicePaymentFormResponse(Optional.empty(), today(), false, List.of());
        }
        Lists lists = invoiceFormService.lists(refresh);
        if (!refresh
                && lists.settings()
                        .filter(settings -> settings.paymentAccounts().isEmpty())
                        .isPresent()) {
            lists = invoiceFormService.lists(true);
        }
        return new InvoicePaymentFormResponse(
                lists.problem().map(Enum::name),
                today(),
                true,
                lists.settings().stream()
                        .flatMap(settings -> settings.paymentAccounts().stream())
                        .map(account -> new InvoicePaymentAccount(account.id(), account.name()))
                        .toList());
    }

    InvoiceResponse recordPayment(UUID id, RecordInvoicePaymentRequest request) {
        CurrentMember member = currentUser.require(Permission.RECORD_PAYMENTS);
        if (request.amount().compareTo(request.amountDue()) > 0) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The payment is more than what is unpaid");
        }
        if (request.date().isAfter(today())) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The payment is in the future");
        }
        if (own(id)) {
            return transactionTemplate.execute(status -> ownInvoiceService.recordPayment(id, request));
        }
        String accountId = request.accountId()
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Choose a bank account"));
        checkAccount(accountId);
        BigDecimal left = request.amountDue().subtract(request.amount());
        PaymentDraft payment = new PaymentDraft(
                "",
                accountId,
                request.date(),
                request.amount(),
                request.reference().map(String::strip).filter(text -> !text.isEmpty()));
        return claimed(id, claim -> {
            Seen live = live(claim.xeroId());
            Runnable audit = () -> auditLogService.recordInvoicePayment(member.userId(), id);
            if (claim.paymentRequestId().equals(Optional.of(request.requestId()))
                    && live.invoice().amountDue().compareTo(left) == 0) {
                // Sent again after a timeout: Xero had booked it all the same
                return save(id, live, member, audit);
            }
            if (!live.invoice().is(InvoiceStatus.AUTHORISED.name())
                    || live.invoice().amountDue().compareTo(request.amountDue()) != 0) {
                throw changed(id, live, member);
            }
            transactionTemplate.executeWithoutResult(status -> locked(id).markPaymentSent(request.requestId()));
            Seen after = change(
                    id,
                    member,
                    new Seen(live.invoice().withPayment(request.amount()), live.asked()),
                    now -> now.amountDue().compareTo(left) == 0,
                    access -> xeroClient.recordPayment(
                            access.token(),
                            access.xeroTenantId(),
                            payment.on(claim.xeroId()),
                            request.requestId().toString()));
            return save(id, after, member, audit);
        });
    }

    /** Whether the invoice is kept in the CRM. NOT_FOUND when the member may not open it. */
    private boolean own(UUID id) {
        return transactionTemplate.execute(status -> invoiceAccess.open(id).own());
    }

    private void checkAccount(String accountId) {
        Lists lists = invoiceFormService.lists(false);
        XeroInvoiceSettings settings = lists.settings()
                .orElseThrow(() -> new CrmException(
                        lists.problem().equals(Optional.of(InvoiceFormService.Problem.UNAVAILABLE))
                                ? ErrorCode.XERO_UNAVAILABLE
                                : ErrorCode.XERO_RECONNECT_NEEDED));
        if (settings.paymentAccounts().stream()
                .noneMatch(account -> account.id().equals(accountId))) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Xero does not have this bank account");
        }
    }

    /** How Xero had the invoice, and when it was asked. */
    private record Seen(XeroInvoice invoice, Instant asked) {}

    private record Claim(String xeroId, Optional<UUID> paymentRequestId) {}

    /**
     * Runs one change of an invoice of a project the member may open. Two at the same moment could both see the
     * same amount due and both be booked, so the second is refused with INVOICE_BUSY. CONFLICT while the invoice
     * is not in Xero.
     */
    private InvoiceResponse claimed(UUID id, Function<Claim, InvoiceResponse> action) {
        Claim claim = transactionTemplate.execute(status -> {
            Invoice invoice = invoiceAccess.lock(id);
            String xeroId = invoice.xeroInvoiceId()
                    .orElseThrow(() -> new CrmException(ErrorCode.CONFLICT, "The invoice is not in Xero yet"));
            invoice.startChange(clock.instant());
            return new Claim(xeroId, invoice.getPaymentRequestId());
        });
        try {
            return action.apply(claim);
        } finally {
            transactionTemplate.executeWithoutResult(
                    status -> invoiceRepository.findAndLockById(id).ifPresent(Invoice::endChange));
        }
    }

    private Invoice locked(UUID id) {
        return invoiceRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    /**
     * Makes a change in Xero and reads the invoice back. Without an answer the change may be made all the same, so
     * then Xero is asked whether it is; if not, the member is told and the CRM still has what Xero has.
     */
    private Seen change(
            UUID id, CurrentMember member, Seen expected, Predicate<XeroInvoice> done, Consumer<Access> change) {
        XeroException noAnswer = null;
        try {
            xeroRequests.call(access -> {
                change.accept(access);
                return true;
            });
        } catch (XeroException e) {
            if (!e.retryable()) {
                throw XeroRequests.forMember(e);
            }
            noAnswer = e;
        }
        Optional<Seen> now = readBack(expected.invoice().id());
        if (noAnswer == null) {
            // It is made, so not being able to read it back is no failure
            return now.orElse(expected);
        }
        if (now.filter(seen -> done.test(seen.invoice())).isPresent()) {
            return now.get();
        }
        now.ifPresent(seen -> save(id, seen, member, () -> {}));
        throw XeroRequests.forMember(noAnswer);
    }

    private Optional<Seen> readBack(String xeroId) {
        try {
            return ask(xeroId);
        } catch (XeroException e) {
            return Optional.empty();
        }
    }

    private Seen live(String xeroId) {
        try {
            return ask(xeroId)
                    .orElseThrow(() -> new CrmException(ErrorCode.XERO_REFUSED, "Xero does not know the invoice"));
        } catch (XeroException e) {
            throw XeroRequests.forMember(e);
        }
    }

    private Optional<Seen> ask(String xeroId) {
        Instant asked = clock.instant();
        return xeroRequests
                .call(access -> xeroClient.getInvoices(access.token(), access.xeroTenantId(), List.of(xeroId)))
                .stream()
                .findFirst()
                .map(invoice -> new Seen(invoice, asked));
    }

    private CrmException changed(UUID id, Seen live, CurrentMember member) {
        save(id, live, member, () -> {});
        return new CrmException(ErrorCode.INVOICE_CHANGED);
    }

    /**
     * Saves what Xero has, unless the hourly sync has saved a newer answer. The row is locked, so the sync cannot
     * make this fail after Xero has changed.
     */
    private InvoiceResponse save(UUID id, Seen seen, CurrentMember member, Runnable also) {
        LocalDate today = today();
        return transactionTemplate.execute(status -> {
            Invoice invoice = locked(id);
            boolean paid =
                    !invoice.syncedAfter(seen.asked()) && invoice.applyFromXero(seen.invoice(), seen.asked(), today);
            if (paid && !invoice.getOwnerId().equals(member.userId())) {
                invoice.getProjectId()
                        .ifPresent(
                                projectId -> invoiceNotificationService.invoicePaid(invoice.getOwnerId(), projectId));
            }
            also.run();
            invoiceRepository.flush();
            return InvoiceService.response(invoice, today);
        });
    }

    /**
     * Asks Xero about one invoice now and saves its answer, instead of waiting for the sync (docs/adr/0015).
     * CONFLICT when the invoice is not in Xero. No transaction is open while Xero is asked.
     */
    InvoiceResponse refresh(UUID id) {
        currentUser.require(Permission.CREATE_INVOICES);
        String xeroId = transactionTemplate.execute(status -> invoiceAccess
                .open(id)
                .xeroInvoiceId()
                .orElseThrow(() -> new CrmException(ErrorCode.CONFLICT, "The invoice is not in Xero")));
        Instant asked = clock.instant();
        Optional<XeroInvoice> answer;
        try {
            answer =
                    xeroRequests
                            .call(access ->
                                    xeroClient.getInvoices(access.token(), access.xeroTenantId(), List.of(xeroId)))
                            .stream()
                            .findFirst();
        } catch (XeroException e) {
            throw XeroRequests.forMember(e);
        }
        return transactionTemplate.execute(status -> {
            LocalDate today = today();
            Invoice invoice = invoiceAccess.lock(id);
            xeroInvoiceCopier.copy(invoice, answer, asked, today);
            invoiceRepository.flush();
            return InvoiceService.response(invoice, today);
        });
    }

    private LocalDate today() {
        return LocalDate.now(
                clock.withZone(ZoneId.of(tenantProfileService.current().timeZone())));
    }
}
