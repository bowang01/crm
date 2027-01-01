package nz.co.fernwork.crm.activities.demo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.activity.ActivityService;
import nz.co.fernwork.crm.activities.activity.ActivityType;
import nz.co.fernwork.crm.activities.activity.dto.CreateActivityRequest;
import nz.co.fernwork.crm.activities.meeting.MeetingService;
import nz.co.fernwork.crm.activities.meeting.MeetingType;
import nz.co.fernwork.crm.activities.meeting.dto.CreateMeetingRequest;
import nz.co.fernwork.crm.activities.task.TaskService;
import nz.co.fernwork.crm.activities.task.TaskStatus;
import nz.co.fernwork.crm.activities.task.dto.ChangeTaskStatusRequest;
import nz.co.fernwork.crm.activities.task.dto.CreateTaskRequest;
import nz.co.fernwork.crm.activities.task.dto.TaskResponse;
import nz.co.fernwork.crm.tenancy.spi.DemoData;
import nz.co.fernwork.crm.tenancy.spi.DemoDataListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The demo business's calls, notes, site visits and tasks (docs/adr/0024), on the open leads and won projects sales
 * made. Each is written as the member who owns the record, so everybody finds their own on the home page: tasks
 * overdue, due today and coming up, and site visits through this week and the next.
 */
@Component
@Order(30)
class ActivitiesDemoDataListener implements DemoDataListener {

    private static final List<String> CALLS = List.of(
            "Called to talk through the job and the timing. Keen to go ahead before winter.",
            "Called back about the quote. Asked about staging the work over two payments.",
            "Left a voicemail; sent a text to ask for a good time to call back.",
            "Talked through the options on the phone. Wants a second price with a cheaper finish.");

    private static final List<String> LEAD_TASKS =
            List.of("Follow up on the quote", "Send the revised price", "Confirm the site visit", "Call back");

    private static final List<String> PROJECT_TASKS =
            List.of("Order materials", "Book the plumber", "Book the council inspection", "Confirm the start date");

    private final ActivityService activityService;
    private final MeetingService meetingService;
    private final TaskService taskService;

    ActivitiesDemoDataListener(
            ActivityService activityService, MeetingService meetingService, TaskService taskService) {
        this.activityService = activityService;
        this.meetingService = meetingService;
        this.taskService = taskService;
    }

    @Override
    public void makeDemoData(DemoData data) {
        List<UUID> leads = data.ids(DemoData.OPEN_LEAD);
        for (int i = 0; i < leads.size(); i++) {
            UUID leadId = leads.get(i);
            int n = i;
            data.as(data.ownerOf(leadId), () -> leadWork(data, leadId, n));
        }
        List<UUID> projects = data.ids(DemoData.WON_PROJECT);
        for (int i = 0; i < projects.size(); i++) {
            UUID projectId = projects.get(i);
            int n = i;
            data.as(data.ownerOf(projectId), () -> projectWork(data, projectId, n));
        }
    }

    private void leadWork(DemoData data, UUID leadId, int i) {
        activityService.create(new CreateActivityRequest(
                Optional.empty(),
                Optional.of(leadId),
                Optional.empty(),
                ActivityType.CALL,
                CALLS.get(i % CALLS.size()),
                Optional.of(data.at(-1 - i % 10, 9 + i % 8, 15)),
                Optional.empty()));
        if (i % 3 == 0) {
            // From two days ago to a week ahead, in working hours
            meetingService.create(new CreateMeetingRequest(
                    Optional.empty(),
                    Optional.of(leadId),
                    Optional.empty(),
                    MeetingType.SITE,
                    "Site visit and measure",
                    data.at(i % 10 - 2, 8 + i % 8, i % 2 == 0 ? 0 : 30),
                    60,
                    Optional.of("On site"),
                    Optional.empty(),
                    Optional.of("Bring the laser measure and the sample boards.")));
        }
        // From three days overdue to four days ahead, so some are due today
        taskService.create(new CreateTaskRequest(
                Optional.empty(),
                Optional.of(leadId),
                Optional.empty(),
                LEAD_TASKS.get(i % LEAD_TASKS.size()),
                Optional.empty(),
                Optional.of(data.day(i % 8 - 3)),
                Optional.empty(),
                Optional.empty()));
    }

    private void projectWork(DemoData data, UUID projectId, int i) {
        activityService.create(new CreateActivityRequest(
                Optional.empty(),
                Optional.empty(),
                Optional.of(projectId),
                ActivityType.NOTE,
                "Deposit received and the start date agreed with the customer.",
                Optional.of(data.at(-2 - i, 14, 0)),
                Optional.empty()));
        for (int t = 0; t < 2; t++) {
            TaskResponse task = taskService.create(new CreateTaskRequest(
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(projectId),
                    PROJECT_TASKS.get((i + t) % PROJECT_TASKS.size()),
                    Optional.empty(),
                    Optional.of(data.day(i % 6 - 1 + t * 5)),
                    Optional.empty(),
                    Optional.empty()));
            if (t == 0 && i % 3 == 0) {
                taskService.changeStatus(task.id(), new ChangeTaskStatusRequest(TaskStatus.DONE, task.version()));
            }
        }
        if (i % 4 == 1) {
            meetingService.create(new CreateMeetingRequest(
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(projectId),
                    MeetingType.SITE,
                    "Progress check on site",
                    data.at(1 + i % 6, 13, 0),
                    45,
                    Optional.of("On site"),
                    Optional.empty(),
                    Optional.empty()));
        }
    }
}
