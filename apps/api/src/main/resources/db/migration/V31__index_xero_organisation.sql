-- The Xero webhook finds the businesses of an organisation before any tenant is known (docs/adr/0015).
CREATE INDEX ix_xero_connections_xero_tenant_id ON xero_connections (xero_tenant_id) WHERE deleted_at IS NULL;
