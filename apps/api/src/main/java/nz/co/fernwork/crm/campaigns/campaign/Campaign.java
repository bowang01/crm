package nz.co.fernwork.crm.campaigns.campaign;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.OwnedEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

@Entity
@Table(name = "campaigns")
class Campaign extends OwnedEntity {
    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false)
    private UUID segmentId;

    @Column(length = 300)
    private String subject;

    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CampaignStatus status = CampaignStatus.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CampaignRepeat repeatEvery;

    private Instant firstSendAt;
    private Instant nextSendAt;

    protected Campaign() {}

    Campaign(UUID owner, Optional<UUID> team) {
        assignOwner(owner, team);
    }

    void edit(
            String name,
            UUID segment,
            Optional<String> subject,
            Optional<String> body,
            CampaignRepeat repeat,
            Optional<Instant> first) {
        if (status == CampaignStatus.SENT || status == CampaignStatus.SCHEDULED) {
            throw new CrmException(ErrorCode.CONFLICT);
        }
        this.name = name;
        segmentId = segment;
        this.subject = subject.filter(value -> !value.isBlank()).orElse(null);
        this.body = body.filter(value -> !value.isBlank()).orElse(null);
        repeatEvery = repeat;
        firstSendAt = first.orElse(null);
        status = CampaignStatus.DRAFT;
        nextSendAt = null;
    }

    void schedule(Instant now, ZoneId zone) {
        if (status != CampaignStatus.DRAFT && status != CampaignStatus.PAUSED) {
            throw new CrmException(ErrorCode.CONFLICT);
        }
        if (subject == null
                || body == null
                || firstSendAt == null
                || (status == CampaignStatus.DRAFT && !firstSendAt.isAfter(now))) {
            throw new CrmException(ErrorCode.CAMPAIGN_CONTENT_REQUIRED);
        }
        nextSendAt = repeatEvery
                .next(firstSendAt, now, zone)
                .orElseThrow(() -> new CrmException(ErrorCode.CAMPAIGN_CONTENT_REQUIRED));
        status = CampaignStatus.SCHEDULED;
    }

    void pause() {
        if (status != CampaignStatus.SCHEDULED) {
            throw new CrmException(ErrorCode.CONFLICT);
        }
        status = CampaignStatus.PAUSED;
        nextSendAt = null;
    }

    void queued(Instant now, ZoneId zone) {
        nextSendAt = repeatEvery.next(firstSendAt, now, zone).orElse(null);
        if (nextSendAt == null) {
            status = CampaignStatus.SENT;
        }
    }

    String name() {
        return name;
    }

    UUID segmentId() {
        return segmentId;
    }

    Optional<String> subject() {
        return Optional.ofNullable(subject);
    }

    Optional<String> body() {
        return Optional.ofNullable(body);
    }

    CampaignStatus status() {
        return status;
    }

    CampaignRepeat repeatEvery() {
        return repeatEvery;
    }

    Optional<Instant> firstSendAt() {
        return Optional.ofNullable(firstSendAt);
    }

    Optional<Instant> nextSendAt() {
        return Optional.ofNullable(nextSendAt);
    }
}
