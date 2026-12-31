package nz.co.fernwork.crm.activities.meeting;

/**
 * The kind of meeting (docs/domain-model.md). A Teams meeting gets its link from an Outlook connection and a Google
 * Meet meeting from a Google Calendar one (docs/adr/0009, docs/adr/0018).
 */
public enum MeetingType {
    SITE,
    TEAMS,
    MEET,
    PHONE
}
