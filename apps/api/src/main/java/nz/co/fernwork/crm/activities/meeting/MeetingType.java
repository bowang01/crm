package nz.co.fernwork.crm.activities.meeting;

/** Meetings only live in the CRM (docs/domain-model.md): the Teams link and Outlook come in phase 2. */
public enum MeetingType {
    SITE,
    TEAMS,
    PHONE
}
