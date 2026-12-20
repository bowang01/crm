package nz.co.fernwork.crm.pool;

/** Where an enquiry is: OPEN ones are in the pool; taking and discarding are final. */
public enum PoolEnquiryStatus {
    OPEN,
    TAKEN,
    DISCARDED
}
