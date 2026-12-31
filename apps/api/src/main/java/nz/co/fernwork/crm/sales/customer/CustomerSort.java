package nz.co.fernwork.crm.sales.customer;

/** Sort orders of the customer list. Ties are broken by id, so pages never overlap. */
public enum CustomerSort {
    NAME,
    COMPANY,
    CREATED
}
