package nz.co.fernwork.crm.activities.spi;

import java.io.InputStream;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.activities.attachment.AttachmentPersonDataService;
import nz.co.fernwork.crm.activities.attachment.AttachmentPersonDataService.StoredFile;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the privacy requests (compliance module) need from the activities tables: export the rows and files
 * of one person, replace their email in the invited people of meetings, and physically delete everything
 * about them. Admins only, and a reviewed exception to the query filters (docs/architecture.md): plain SQL
 * that ignores the soft-delete condition and the access scope, with the tenant condition always there.
 * The purge runs before the sales purge, because these rows point at the customer, lead and project.
 */
@Service
public class ActivityPersonDataService {

    private static final List<String> HIDDEN_COLUMNS = List.of("tenant_id", "version", "storage_key", "thumbnail_key");

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;
    private final AttachmentPersonDataService attachmentPersonDataService;
    private final CurrentUser currentUser;
    private final Clock clock;

    ActivityPersonDataService(
            JdbcClient jdbcClient,
            JsonMapper jsonMapper,
            AttachmentPersonDataService attachmentPersonDataService,
            CurrentUser currentUser,
            Clock clock) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
        this.attachmentPersonDataService = attachmentPersonDataService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** A file of the person to put into the export. */
    public record PersonFile(String entryName, StoredFile file) {}

    /**
     * Activities, tasks, meetings and the file list of the customer. Meetings of other customers that list one
     * of the emails are included with their title and time only ("meetingsInvitedTo").
     */
    @Transactional(readOnly = true)
    public Map<String, List<ObjectNode>> export(UUID customerId, Set<String> emails) {
        UUID tenantId = requireAdmin().tenantId();
        Map<String, List<ObjectNode>> sections = new LinkedHashMap<>();
        sections.put(
                "activities",
                rows(
                        "select to_jsonb(t)::text from activities t where tenant_id = ? and customer_id = ? order by id",
                        tenantId,
                        customerId));
        sections.put(
                "tasks",
                rows(
                        "select to_jsonb(t)::text from tasks t where tenant_id = ? and customer_id = ? order by id",
                        tenantId,
                        customerId));
        sections.put(
                "meetings",
                rows(
                        "select to_jsonb(t)::text from meetings t where tenant_id = ? and customer_id = ? order by id",
                        tenantId,
                        customerId));
        sections.put(
                "files",
                rows(
                        "select to_jsonb(t)::text from attachments t where tenant_id = ? and customer_id = ? order by id",
                        tenantId,
                        customerId));
        sections.put(
                "meetingsInvitedTo",
                emails.isEmpty() ? List.of() : rows("""
                select jsonb_build_object('id', id, 'title', title, 'startsAt', starts_at)::text from meetings m
                where tenant_id = ? and customer_id <> ? and exists (
                    select 1 from jsonb_array_elements_text(m.attendees) e where lower(e) = any (?))
                order by starts_at, id
                """, tenantId, customerId, emails.toArray(new String[0])));
        return sections;
    }

    /** The files to put into the export, named so that two files with the same name do not collide. */
    @Transactional(readOnly = true)
    public List<PersonFile> files(UUID customerId) {
        requireAdmin();
        List<PersonFile> files = new ArrayList<>();
        for (StoredFile file : attachmentPersonDataService.filesOf(customerId)) {
            files.add(new PersonFile("files/" + file.id() + "-" + safeName(file.fileName()), file));
        }
        return files;
    }

    /** The content of one of the files; the caller closes it. */
    public InputStream open(PersonFile file) {
        requireAdmin();
        return attachmentPersonDataService.open(file.file().storageKey());
    }

    /**
     * Replaces each old email in the invited people of every meeting of the tenant with the new one, or removes
     * it when there is none. Matching ignores case.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void replaceInvitedEmail(Set<String> oldEmails, Optional<String> newEmail) {
        UUID tenantId = requireAdmin().tenantId();
        if (oldEmails.isEmpty()) {
            return;
        }
        jdbcClient
                .sql("""
                        update meetings m set updated_at = ?, version = version + 1,
                            calendar_sync_state = case when calendar_sync_state = 'NONE' then 'NONE'
                                                       else 'PENDING' end,
                            attendees = coalesce((
                                select jsonb_agg(distinct_value order by first_position)
                                from (
                                    select case when lower(e.value) = any (?) then ?::text else e.value end as distinct_value,
                                           min(e.position) as first_position
                                    from jsonb_array_elements_text(m.attendees) with ordinality as e(value, position)
                                    where not (lower(e.value) = any (?) and ?::text is null)
                                    group by 1
                                ) kept
                            ), '[]'::jsonb)
                        where tenant_id = ? and exists (
                            select 1 from jsonb_array_elements_text(m.attendees) e where lower(e) = any (?))
                        """)
                .params(
                        Timestamp.from(clock.instant()),
                        oldEmails.toArray(new String[0]),
                        newEmail.orElse(null),
                        oldEmails.toArray(new String[0]),
                        newEmail.orElse(null),
                        tenantId,
                        oldEmails.toArray(new String[0]))
                .update();
    }

    /**
     * Deletes the activities, tasks, meetings, files (rows and content) and notifications of the customer,
     * and removes the emails from the invited people of other meetings. Returns the Outlook events of the
     * deleted meetings.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<CalendarEventRef> purge(UUID customerId, Set<String> emails) {
        UUID tenantId = requireAdmin().tenantId();
        // The events in Outlook outlive the rows: the caller has them removed after the commit
        List<CalendarEventRef> events = jdbcClient
                .sql("""
                        select calendar_user_id, calendar_event_id from meetings
                        where tenant_id = ? and customer_id = ?
                          and calendar_event_id is not null and calendar_user_id is not null
                        """)
                .params(tenantId, customerId)
                .query((rs, row) -> new CalendarEventRef(rs.getObject(1, UUID.class), rs.getString(2)))
                .list();
        jdbcClient
                .sql("""
                        delete from notifications where tenant_id = ? and entity_id in (
                            select id from customers where tenant_id = ? and id = ?
                            union select id from leads where tenant_id = ? and customer_id = ?
                            union select id from projects where tenant_id = ? and customer_id = ?
                            union select id from quotes where tenant_id = ? and customer_id = ?
                            union select id from tasks where tenant_id = ? and customer_id = ?)
                        """)
                .params(
                        tenantId,
                        tenantId,
                        customerId,
                        tenantId,
                        customerId,
                        tenantId,
                        customerId,
                        tenantId,
                        customerId,
                        tenantId,
                        customerId)
                .update();
        delete("activities", tenantId, customerId);
        delete("tasks", tenantId, customerId);
        delete("meetings", tenantId, customerId);
        attachmentPersonDataService.purge(customerId);
        replaceInvitedEmail(emails, Optional.empty());
        return events;
    }

    /** An event in the Outlook calendar of a member, left behind by a purged meeting. */
    public record CalendarEventRef(UUID calendarUserId, String eventId) {}

    private void delete(String table, UUID tenantId, UUID customerId) {
        jdbcClient
                .sql("delete from " + table + " where tenant_id = ? and customer_id = ?")
                .params(tenantId, customerId)
                .update();
    }

    private List<ObjectNode> rows(String sql, Object... params) {
        List<ObjectNode> rows = new ArrayList<>();
        for (String json :
                jdbcClient.sql(sql).params(params).query(String.class).list()) {
            ObjectNode row = (ObjectNode) jsonMapper.readTree(json);
            row.remove(HIDDEN_COLUMNS);
            rows.add(row);
        }
        return rows;
    }

    private CurrentMember requireAdmin() {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }

    private static String safeName(String fileName) {
        return fileName.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
    }
}
