package nz.co.fernwork.crm.settings.lifecyclestage;

/** The fixed stages: they cannot be deleted. Open stages have no outcome. */
public enum StageOutcome {
    WON,
    LOST,
    DISQUALIFIED,
    COMPLETED
}
