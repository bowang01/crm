package nz.co.fernwork.crm.campaigns.segment;

import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * The conditions of a segment, combined with "and", as stored in segments.rule (docs/domain-model.md,
 * "Segments"). A null condition is not set.
 */
public record SegmentRule(
        SegmentWho who,
        UUID stageId,
        SegmentPeriod completed,
        SegmentPeriod since,
        UUID sourceId,
        UUID enquiryTypeId,
        String city) {

    public SegmentRule {
        if (who != SegmentWho.CUSTOMERS && (stageId != null || completed != null)) {
            throw new CrmException(
                    ErrorCode.VALIDATION_FAILED, "Status and completed project are conditions for customers only");
        }
        city = city == null || city.isBlank() ? null : city.strip();
    }
}
