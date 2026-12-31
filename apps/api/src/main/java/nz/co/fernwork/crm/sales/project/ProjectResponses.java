package nz.co.fernwork.crm.sales.project;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.project.dto.ProjectListItemResponse;
import nz.co.fernwork.crm.sales.project.dto.ProjectResponse;
import nz.co.fernwork.crm.sales.project.dto.ProjectResponse.ProjectCustomerResponse;
import nz.co.fernwork.crm.sales.project.dto.ProjectResponse.ProjectRefResponse;
import nz.co.fernwork.crm.sales.project.dto.ProjectResponse.ProjectStageResponse;

/** Turns rows into API records. */
final class ProjectResponses {

    private ProjectResponses() {}

    static ProjectResponse detail(ProjectRow row, Optional<ProjectCustomerResponse> customer) {
        return new ProjectResponse(
                row.id(),
                row.name(),
                customer,
                Optional.ofNullable(row.leadId()),
                stage(row.stageId(), row.stageName(), row.stageColor(), row.completed()),
                ref(row.enquiryTypeId(), row.enquiryTypeName()),
                Optional.ofNullable(row.description()),
                Optional.ofNullable(row.siteAddress()),
                Optional.ofNullable(row.amount()),
                Optional.ofNullable(row.startDate()),
                Optional.ofNullable(row.dueDate()),
                Optional.ofNullable(row.completedAt()),
                ref(row.ownerId(), row.ownerName()),
                ref(row.teamId(), row.teamName()),
                row.createdAt(),
                row.updatedAt(),
                row.version());
    }

    static ProjectListItemResponse item(ProjectRow row, Map<UUID, String> customerNames) {
        return new ProjectListItemResponse(
                row.id(),
                row.name(),
                ref(row.customerId(), customerNames.get(row.customerId())),
                stage(row.stageId(), row.stageName(), row.stageColor(), row.completed()),
                ref(row.enquiryTypeId(), row.enquiryTypeName()),
                Optional.ofNullable(row.amount()),
                Optional.ofNullable(row.dueDate()),
                ref(row.ownerId(), row.ownerName()),
                row.createdAt(),
                Optional.ofNullable(row.completedAt()),
                row.version());
    }

    static ProjectStageResponse stage(ProjectStageRow row) {
        return stage(row.id(), row.name(), row.color(), row.completed());
    }

    private static ProjectStageResponse stage(UUID id, String name, String color, boolean completed) {
        return new ProjectStageResponse(id, name, color, completed);
    }

    /** A link whose row is not visible (e.g. a deleted team) has an id but no name, and is left out. */
    private static Optional<ProjectRefResponse> ref(UUID id, String name) {
        return id == null || name == null ? Optional.empty() : Optional.of(new ProjectRefResponse(id, name));
    }
}
