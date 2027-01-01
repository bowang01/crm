package nz.co.fernwork.crm.tenancy.demo;

/**
 * The three ways into the demo business (docs/adr/0024), one invented member each. The addresses are under
 * example.com, which is reserved for examples and never delivers mail.
 */
public enum DemoRole {
    ADMIN("Admin", "aroha.bennett@demo.example.com", "Aroha Bennett"),
    MANAGER("Manager", "james.whitfield@demo.example.com", "James Whitfield"),
    SALES_REP("Sales rep", "priya.nair@demo.example.com", "Priya Nair");

    private final String roleName;
    private final String email;
    private final String displayName;

    DemoRole(String roleName, String email, String displayName) {
        this.roleName = roleName;
        this.email = email;
        this.displayName = displayName;
    }

    /** The name of the default role this member holds. */
    String roleName() {
        return roleName;
    }

    String email() {
        return email;
    }

    String displayName() {
        return displayName;
    }
}
