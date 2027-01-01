package nz.co.fernwork.crm.tenancy.spi;

/**
 * Makes one module's invented records for the demo business (docs/adr/0024), each time it is reset. The reset runs
 * every listener in @Order, in one transaction of the demo tenant, as its Admin: a listener writes through its
 * module's own services, so the business rules apply, and may use what earlier listeners put into the DemoData.
 */
public interface DemoDataListener {

    void makeDemoData(DemoData data);
}
