package nz.co.fernwork.crm.invoicing.connection.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.invoicing.connection.InvoiceFormField;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionStatus;

/**
 * The Xero connection of the business. {@code available} is false when the server cannot store tokens or has
 * no Xero app; {@code local} is true when connecting only pretends; {@code newInvoicesInXero} is false when the CRM
 * makes new invoices, always so without a connection. {@code syncFailing} is true once syncing has failed long
 * enough to tell the admins, until a sync succeeds; {@code lastSyncErrorCode} says why the last one failed
 * (docs/adr/0015).
 */
public record XeroConnectionResponse(
        @Schema(requiredMode = REQUIRED) boolean available,
        @Schema(requiredMode = REQUIRED) boolean local,
        @Schema(requiredMode = REQUIRED) boolean connected,
        Optional<XeroConnectionStatus> status,
        Optional<String> organisationName,
        Optional<String> salesAccountCode,
        @Schema(requiredMode = REQUIRED) List<InvoiceFormField> hiddenInvoiceFields,
        @Schema(requiredMode = REQUIRED) boolean newInvoicesInXero,
        Optional<Instant> lastSyncSucceededAt,
        @Schema(requiredMode = REQUIRED) boolean syncFailing,
        Optional<String> lastSyncErrorCode,
        @Schema(requiredMode = REQUIRED) int version) {}
