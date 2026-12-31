package nz.co.fernwork.crm.invoicing.invoice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.InvoiceNotificationService;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService.Access;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService.FormSettings;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceAmounts.LineAmount;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceFormService.Lists;
import nz.co.fernwork.crm.invoicing.invoice.dto.RecordInvoicePaymentRequest;
import nz.co.fernwork.crm.invoicing.provider.XeroClient;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.XeroInvoice;
import nz.co.fernwork.crm.invoicing.provider.XeroException;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.PaymentAccount;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.transaction.PlatformTransactionManager;

/** A payment must never be booked twice, also when Xero answers too late. */
class InvoiceActionServiceTests {

    private static final Instant NOW = Instant.parse("2026-12-24T00:00:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-12-24");
    private static final UUID ID = UUID.randomUUID();

    private final XeroClient xero = mock(XeroClient.class);
    private final Invoice invoice = authorised();
    private InvoiceActionService service;

    /** What Xero has; a booked payment lowers it. */
    private XeroInvoice inXero = xeroInvoice();

    private int booked;
    private boolean answersTooLate;

    @BeforeEach
    void setUp() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        InvoiceAccess access = mock(InvoiceAccess.class);
        when(access.open(ID)).thenReturn(invoice);
        when(access.lock(ID)).thenReturn(invoice);
        when(invoices.findAndLockById(ID)).thenReturn(Optional.of(invoice));
        InvoiceFormService form = mock(InvoiceFormService.class);
        when(form.lists(anyBoolean()))
                .thenReturn(new Lists(
                        mock(FormSettings.class),
                        Optional.of(new XeroInvoiceSettings(
                                List.of(),
                                List.of(),
                                List.of(),
                                List.of(),
                                List.of(),
                                List.of(new PaymentAccount("bank", "Bank")))),
                        Optional.empty()));
        XeroConnectionService connection = mock(XeroConnectionService.class);
        when(connection.accessFor()).thenReturn(new Access(Access.Kind.READY, "t", "o", "200"));
        when(xero.getInvoices(any(), any(), any())).thenAnswer(call -> List.of(inXero));
        Mockito.doAnswer(call -> {
                    booked++;
                    inXero = inXero.withPayment(new BigDecimal("50.00"));
                    if (answersTooLate) {
                        throw new XeroException(XeroException.UNAVAILABLE, true);
                    }
                    return null;
                })
                .when(xero)
                .recordPayment(any(), any(), any(), any());
        CurrentUser user = mock(CurrentUser.class);
        CurrentMember member = mock(CurrentMember.class);
        when(member.userId()).thenReturn(UUID.randomUUID());
        when(user.require(Permission.RECORD_PAYMENTS)).thenReturn(member);
        TenantProfileService profile = mock(TenantProfileService.class);
        when(profile.current()).thenReturn(new TenantProfileService.TenantProfile("ABC", "UTC", "NZD"));
        service = new InvoiceActionService(
                invoices,
                form,
                access,
                mock(OwnInvoiceService.class),
                new XeroRequests(connection),
                xero,
                mock(InvoiceNotificationService.class),
                mock(XeroInvoiceCopier.class),
                mock(AuditLogService.class),
                profile,
                user,
                mock(PlatformTransactionManager.class),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static XeroInvoice xeroInvoice() {
        return new XeroInvoice(
                "xero-1",
                Optional.of("INV-0001"),
                "AUTHORISED",
                TODAY.plusDays(20),
                new BigDecimal("100.00"),
                new BigDecimal("15.00"),
                new BigDecimal("115.00"),
                new BigDecimal("115.00"),
                new BigDecimal("0.00"));
    }

    private static Invoice authorised() {
        Invoice invoice = Invoice.creating(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                new BigDecimal("100"),
                new InvoiceContent(Optional.empty(), Optional.empty(), InvoiceTaxMode.EXCLUSIVE, true, List.of()),
                TODAY,
                TODAY.plusDays(20),
                new BigDecimal("0.1500"),
                new InvoiceAmounts(
                        new BigDecimal("100.00"),
                        new BigDecimal("15.00"),
                        new BigDecimal("115.00"),
                        List.of(new LineAmount(new BigDecimal("100.00"), new BigDecimal("15.00")))),
                "[]",
                "{}",
                UUID.randomUUID(),
                Optional.empty());
        invoice.markCreated(xeroInvoice(), NOW.minusSeconds(60), TODAY);
        return invoice;
    }

    private static RecordInvoicePaymentRequest payment(UUID requestId) {
        return new RecordInvoicePaymentRequest(
                requestId,
                Optional.of("bank"),
                TODAY,
                new BigDecimal("50.00"),
                new BigDecimal("115.00"),
                Optional.empty());
    }

    @Test
    void aPaymentThatXeroBookedButAnsweredTooLateCountsAsBooked() {
        answersTooLate = true;

        service.recordPayment(ID, payment(UUID.randomUUID()));

        assertThat(invoice.getAmountDue()).isEqualByComparingTo("65.00");
        assertThat(booked).isEqualTo(1);
    }

    @Test
    void theSamePaymentSentAgainIsNotBookedAgain() {
        UUID requestId = UUID.randomUUID();
        service.recordPayment(ID, payment(requestId));
        service.recordPayment(ID, payment(requestId));

        assertThat(booked).isEqualTo(1);
    }

    @Test
    void anotherPaymentOnAnAmountThatHasChangedIsRefusedAndTheNewAmountIsSaved() {
        inXero = inXero.withPayment(new BigDecimal("50.00"));

        assertThatThrownBy(() -> service.recordPayment(ID, payment(UUID.randomUUID())))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.INVOICE_CHANGED));
        assertThat(booked).isZero();
        assertThat(invoice.getAmountDue()).isEqualByComparingTo("65.00");
    }
}
