-- The owner of a project is told when one of its invoices is paid.

COMMENT ON COLUMN notifications.type IS 'What happened; the UI builds the text from it. Values: TASK_DUE, RECORD_ASSIGNED, MENTION, QUOTE_ACCEPTED, QUOTE_DECLINED, INVOICE_OVERDUE, INVOICE_PAID, REPLY_RECEIVED, REVIEW_RECEIVED.';
