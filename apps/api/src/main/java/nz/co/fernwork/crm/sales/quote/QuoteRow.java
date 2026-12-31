package nz.co.fernwork.crm.sales.quote;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One quote as JPQL selects it; nullable columns stay null here and become Optional in the response. */
record QuoteRow(
        UUID id,
        String number,
        String title,
        QuoteStatus status,
        LocalDate issueDate,
        LocalDate validUntil,
        BigDecimal gstRate,
        BigDecimal subtotal,
        BigDecimal gst,
        BigDecimal total,
        String note,
        UUID leadId,
        UUID customerId,
        UUID ownerId,
        String ownerName,
        Instant createdAt,
        int version,
        String answerToken,
        Instant answeredAt,
        String answeredByName,
        String answerNote) {}
