# 0004 Quote PDF

- Date: 2026-12-19
- Status: Accepted

## Context

- A business sends its quotes to customers as PDF files. In phase 1 the user downloads the PDF and sends it themselves; in phase 2 the CRM emails it (Sprint 12) and customers accept quotes online (Sprint 15), so the server must be able to make the same PDF without a browser
- A quote shows the business details (name, GST number, NZBN, address), the customer, the lines, the totals excluding and including GST, the note and the quote terms. The layout is one table with a header and a footer; it does not change per tenant
- Names in New Zealand often have macrons (Māori, Tāmaki). The 14 standard PDF fonts cover only Latin-1, which has no macrons, so a font must be embedded
- Options considered:
  - Printing a page in the browser: no dependency, but the server has no PDF to email later, and every browser prints differently
  - HTML and CSS to PDF (openhtmltopdf): layout in templates, but it brings PDFBox and usually a template engine, and the original project is archived
  - OpenPDF (com.github.librepdf:openpdf): builds the document with tables and paragraphs in Java; no required runtime dependencies; LGPL 2.1 or MPL 2.0; maintained, with Java 21 support

## Decision

- Quote PDFs are made on the server with OpenPDF 3.0.x (3.0.8, package org.openpdf), the line before the new 4.0 major (docs/sprints.local.md: established majors, not the newest)
- Noto Sans Regular and Bold (SIL Open Font License 1.1, licence file next to them in src/main/resources/fonts) are embedded as subsets with Identity-H encoding, so every character of NZ English and te reo Māori prints
- GET /api/v1/quotes/{id}/pdf answers application/pdf with the same access rule as the quote itself. The document is made on request and not stored: a sent quote never changes, so the same quote always gives the same content
- Amounts and dates are formatted like the app: NZD and dd/MM/yyyy for the en-NZ locale

## Consequences

- One new Maven dependency and about 1.2 MB of font files in the API image
- The layout lives in Java (sales.quote.QuotePdfWriter). A tenant cannot change it; templates per tenant would need a new decision
- Emailing a quote in phase 2 reuses the same writer
- The business details and terms are read when the PDF is made: when the business changes its address, an old quote prints the new address. Only the quote's own lines, amounts and GST rate are snapshots
