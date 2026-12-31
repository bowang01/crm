package nz.co.fernwork.crm.shared.security;

/** Which leads, projects and customers a role sees and edits (docs/domain-model.md). */
public enum AccessScope {
    OWN,
    TEAM,
    ALL
}
