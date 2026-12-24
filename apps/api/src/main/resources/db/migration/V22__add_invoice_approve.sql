-- An invoice can be approved in Xero right away instead of being left as a draft.

ALTER TABLE invoices ADD COLUMN approve boolean NOT NULL DEFAULT false;

COMMENT ON COLUMN invoices.approve IS 'Whether the member asked for an approved invoice; false makes a draft in Xero. The status tells what it is now.';
