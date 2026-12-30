# 0020 Two-way Google Calendar sync and planning meetings from the home calendar

- Date: 2026-12-30
- Status: Accepted
- Changes: ADR 0009 and ADR 0018 ("one way only" no longer holds for Google Calendar)

## Context

- Members plan their day in Google Calendar. When they move, rename or delete a CRM meeting there, the CRM still shows the old meeting, and its next change puts the old details back into Google
- The home calendar only shows meetings. A member who sees a free slot has to open a customer, lead or project to plan a meeting there
- ADR 0009 kept the CRM as the only record and wrote one way, so that no change notifications (a public webhook with renewals) were needed. Google's incremental sync works by polling with a sync token, so reading back needs no webhook
- `calendar.events`, the scope ADR 0018 already asks for, allows reading events. No new scope and no new Google review are needed

## Decision

### Planning from the home calendar

- A click on a free slot in the day or week view plans a meeting at that time. Dragging over several slots also sets its length. A click on a day in the month view plans one at 9 am. The compact month view (a narrow column or a phone) has a "+" for the chosen day
- A meeting must still belong to a customer (docs/domain-model.md). The form asks for the customer, and then optionally for one of its open leads or unfinished projects. The API is unchanged
- The form shows and reads its times in the business's time zone, as the calendar does, whatever the time zone of the member's computer

### Reading changes back from Google

- Only Google. Outlook stays one way, as in ADR 0009; its Graph delta query can be added later behind the same `CalendarClient.listChanges`
- Only events the CRM made are read back. A change is matched on the event id and on the member whose calendar holds it (`meetings.calendar_event_id`, `calendar_user_id`, `calendar_provider` GOOGLE). Events made in Google alone are ignored: a meeting needs a customer, and the CRM does not guess one
- Every five minutes a job finds the tenants with a working Google connection. A job per tenant then reads, for each such member, the changes since their sync token (`events.list` on the primary calendar with `syncToken`, `showDeleted`, a field mask, 250 a page)
  - A member's first read, after connecting and after Google refuses the token (410), lists the events from 30 days back without a token, as Google's sync guide does, and keeps the token that comes with the last page
  - Each page is applied in its own transaction. The token is stored only after the last page, so a job that dies reads the same changes again, which does no harm
  - A token read for an earlier connection of the member is not stored
- A meeting takes a change only when all of these hold:
  - It is planned, not deleted and in step with its event (`calendar_sync_state` SYNCED)
  - The change is not the CRM's own write read back: Google's etag differs from the one kept with the meeting (`meetings.calendar_event_etag`, stored with every write)
  - The change is not older than the CRM's last write of the event. `updated` comes from Google and `meetings.calendar_written_at` is set when a write succeeds. A change listed just before a CRM write and applied just after it would otherwise undo that write, or delete a meeting whose event the CRM had just put back
- **The CRM wins a conflict.** While a change made in the CRM waits to be written (PENDING or SYNCING), a change from Google is ignored, and the CRM's write then overwrites the event. The same holds for a meeting whose write FAILED: the sync token moves past the Google change, and a later retry writes the CRM's version
- What is read back:
  - The title. An empty one keeps the CRM's
  - The start, and the length (kept between 5 minutes and a day)
  - The place and the note. Google's own editor writes HTML into the description, so it is turned into text
  - The invited people, without the member themselves, at most 50
  - The Meet link, for a Google Meet meeting only. The type stays the CRM's, and a site visit or a phone call has no link. A link removed in Google stays in the CRM
  - All of these are cut to the lengths a member's own edit allows
  - The meeting type never changes
  - An all-day event keeps the meeting's time
  - A recurrence added in Google is ignored
- A change that holds what the meeting already holds changes nothing either; only its etag is kept
- A description is read as HTML only when it holds the tags Google's editor writes (br, b, i, u, a, p, div, span, lists, strong, em). A note the CRM wrote with angle brackets in it, such as "Meet at <Gate> 3", comes back unchanged
- An applied change raises the meeting's `version`, so a member's form that was opened before it is refused as changed meanwhile
- **An event deleted or cancelled in Google deletes its planned meeting** (soft delete). Its event columns are cleared, so the CRM does not try to delete the event again, and the audit log gets a DELETE with the meeting's owner as the user. A meeting that is done stays, as the record of what happened, and only no longer points at the event. An event moved to another calendar reads as cancelled in the primary one and counts as deleted

### Privacy

- Nothing new leaves the CRM. What is read back is what the member typed into their own calendar about a CRM meeting, including the addresses of invited people. These were already personal information of the meeting: export, correction and purge cover them as before
- Logs hold only ids and numbers, never a title, a note or an address

## Consequences

- No new dependency. jsoup, already used for email, turns descriptions into text
- Migrations:
  - V36: `calendar_connections.sync_token`, `calendar_connections.pulled_at` and `meetings.calendar_event_etag`
  - V37: `meetings.calendar_written_at`, and an index on (tenant_id, calendar_user_id, calendar_event_id) for matching events
  - V38: `meetings.calendar_claimed_at`, the claim of a running write
- A member who left the business is not read back: the connection gives no token for a member whose membership is no longer active
- A change made in Google shows in the CRM within about five minutes. A change made in the CRM reaches the calendar within about 15 seconds (JobRunr checks its queue that often): after the member's change is committed, a write job for that tenant is queued at once (`activities.spi.MeetingCalendarListener`, implemented in the calendar module). The job every minute stays, for hand-overs, deletions of records and anything the immediate job missed (a failure to queue it is only logged: the meeting is saved). This holds for Outlook too
- A meeting edited while its event is being written is not taken by a second job at once, which would make a second event: the claim of a write (`meetings.calendar_claimed_at`, V38) holds it until that write is recorded, or for ten minutes when the job died. The edit is then written by the next job, at the latest within the minute
- Google's consent screen lets the member leave the calendar out while the sign-in still succeeds; every call would then be refused with 403. On connecting, the scopes Google says it granted (the `scope` of the token answer) must include `calendar.events` (or the whole `calendar`). If they do not, no connection is saved (an existing one stays as it was) and the member returns with `?calendar=noCalendarAccess`, which asks them to connect again and allow the calendar
- A failed call to Google or Microsoft is logged with the HTTP status it answered (for example `REJECTED (HTTP 403)`), next to the meeting or member id. A status is no personal data, and it tells a Calendar API that is not enabled or a scope that was not granted (both 403) from a timeout
- A member who edits the same meeting in both places within a few minutes keeps the CRM's version
- Deleting in Google is now as final for a planned meeting as deleting in the CRM: a member who removes an event from their calendar by mistake has to plan the meeting again
- The CRM keeps the edits a member makes to an event in Google, so these no longer get overwritten
