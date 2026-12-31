package nz.co.fernwork.crm.settings.lifecyclestage;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.settings.lifecyclestage.dto.LifecycleStageResponse;
import nz.co.fernwork.crm.settings.lifecyclestage.dto.SaveLifecycleStagesRequest;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Manages the lifecycle stages of the current tenant. */
@Service
public class LifecycleStageService {

    /** The customer statuses tenant_settings points to. */
    public record DefaultCustomerStages(UUID newCustomerStageId, UUID wonCustomerStageId) {}

    private final LifecycleStageRepository lifecycleStageRepository;
    private final LifecycleStageUsage lifecycleStageUsage;
    private final CurrentUser currentUser;
    private final Clock clock;

    LifecycleStageService(
            LifecycleStageRepository lifecycleStageRepository,
            LifecycleStageUsage lifecycleStageUsage,
            CurrentUser currentUser,
            Clock clock) {
        this.lifecycleStageRepository = lifecycleStageRepository;
        this.lifecycleStageUsage = lifecycleStageUsage;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * The stages of one kind in their order. Every member reads them; whether a stage is in use and how
     * many records it has only members who may change the settings.
     */
    @Transactional(readOnly = true)
    public List<LifecycleStageResponse> list(StageKind kind) {
        CurrentMember member = currentUser.requireMember();
        List<LifecycleStage> stages = lifecycleStageRepository.findByKindOrderByPosition(kind);
        if (!member.may(Permission.MANAGE_SETTINGS)) {
            return stages.stream()
                    .map(stage -> toResponse(stage, Optional.empty(), Optional.empty()))
                    .toList();
        }
        Map<UUID, Long> counts = lifecycleStageUsage.countRecords(
                member.tenantId(),
                kind,
                stages.stream().map(LifecycleStage::getId).toList());
        Set<UUID> settingsReferences = settingsReferences(member.tenantId(), kind);
        return stages.stream()
                .map(stage -> {
                    long count = counts.getOrDefault(stage.getId(), 0L);
                    boolean inUse = count > 0 || settingsReferences.contains(stage.getId());
                    return toResponse(stage, Optional.of(inUse), Optional.of(count));
                })
                .toList();
    }

    /**
     * Saves all stages of one kind at once: adds, renames, recolours, reorders and deletes. Fixed stages
     * stay after the open ones. Locks the stages of the kind first (docs/architecture.md, "Settings rows
     * in use"), so a link written at the same time cannot point to a stage deleted here.
     */
    @Transactional
    public List<LifecycleStageResponse> save(StageKind kind, SaveLifecycleStagesRequest request) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        List<LifecycleStage> existing = lifecycleStageRepository.findAndLockByKind(kind);
        Map<UUID, LifecycleStage> byId = new HashMap<>();
        existing.forEach(stage -> byId.put(stage.getId(), stage));

        List<SaveLifecycleStagesRequest.Stage> openItems = new ArrayList<>();
        Map<UUID, String> fixedColors = new HashMap<>();
        Set<UUID> listed = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (SaveLifecycleStagesRequest.Stage item : request.stages()) {
            Optional<LifecycleStage> stage = item.id().map(id -> find(byId, id));
            if (stage.isPresent()) {
                stage.get().checkVersion(item.version());
                if (!listed.add(stage.get().getId())) {
                    throw new CrmException(ErrorCode.VALIDATION_FAILED, "A stage is listed twice");
                }
            }
            boolean fixed = stage.map(LifecycleStage::isFixed).orElse(false);
            String name = fixed ? stage.get().getName() : item.name().strip();
            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                throw new CrmException(ErrorCode.NAME_TAKEN);
            }
            if (fixed) {
                fixedColors.put(stage.get().getId(), item.color());
            } else {
                openItems.add(item);
            }
        }
        if (openItems.isEmpty()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "At least one open stage is needed");
        }

        List<LifecycleStage> toDelete = new ArrayList<>();
        for (SaveLifecycleStagesRequest.DeletedStage deleted : request.deleted()) {
            LifecycleStage stage = find(byId, deleted.id());
            stage.checkVersion(deleted.version());
            if (stage.isFixed() || listed.contains(stage.getId())) {
                throw new CrmException(ErrorCode.CONFLICT, "A fixed or listed stage cannot be deleted");
            }
            toDelete.add(stage);
        }
        for (LifecycleStage stage : existing) {
            boolean handled = stage.isFixed() || listed.contains(stage.getId()) || toDelete.contains(stage);
            if (!handled) {
                // Added by somebody else after the list was read
                throw new CrmException(ErrorCode.CONCURRENCY_CONFLICT);
            }
            if (stage.isFixed() && !listed.contains(stage.getId())) {
                // A fixed stage that is not listed keeps its name, which is then taken too
                if (!names.add(stage.getName().toLowerCase(Locale.ROOT))) {
                    throw new CrmException(ErrorCode.NAME_TAKEN);
                }
            }
        }

        delete(member.tenantId(), kind, toDelete);
        renameForSwap(openItems, byId);

        int position = 0;
        for (SaveLifecycleStagesRequest.Stage item : openItems) {
            position++;
            String name = item.name().strip();
            if (item.id().isPresent()) {
                LifecycleStage stage = byId.get(item.id().get());
                stage.changeOpenStage(name, item.color(), item.needsQuote());
                stage.moveTo(position);
            } else {
                lifecycleStageRepository.save(
                        LifecycleStage.open(kind, name, item.color(), position, item.needsQuote()));
            }
        }
        List<LifecycleStage> fixedStages = existing.stream()
                .filter(LifecycleStage::isFixed)
                .sorted(Comparator.comparingInt(LifecycleStage::getPosition))
                .toList();
        for (LifecycleStage stage : fixedStages) {
            Optional.ofNullable(fixedColors.get(stage.getId())).ifPresent(stage::changeColor);
            stage.moveTo(++position);
        }
        lifecycleStageRepository.flush();
        return list(kind);
    }

    private static LifecycleStage find(Map<UUID, LifecycleStage> byId, UUID id) {
        return Optional.ofNullable(byId.get(id)).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private void delete(UUID tenantId, StageKind kind, List<LifecycleStage> toDelete) {
        if (toDelete.isEmpty()) {
            return;
        }
        Map<UUID, Long> counts = lifecycleStageUsage.countRecords(
                tenantId, kind, toDelete.stream().map(LifecycleStage::getId).toList());
        Set<UUID> settingsReferences = settingsReferences(tenantId, kind);
        for (LifecycleStage stage : toDelete) {
            if (counts.containsKey(stage.getId()) || settingsReferences.contains(stage.getId())) {
                throw new CrmException(ErrorCode.IN_USE);
            }
            stage.delete(clock.instant());
        }
        // Deleted names may be used again by the stages written below
        lifecycleStageRepository.flush();
    }

    private Set<UUID> settingsReferences(UUID tenantId, StageKind kind) {
        return kind == StageKind.CUSTOMER ? lifecycleStageUsage.settingsReferences(tenantId) : Set.of();
    }

    /** Stages whose name changes get a placeholder first, so two stages can swap names. */
    private void renameForSwap(List<SaveLifecycleStagesRequest.Stage> openItems, Map<UUID, LifecycleStage> byId) {
        boolean renamed = false;
        for (SaveLifecycleStagesRequest.Stage item : openItems) {
            if (item.id().isPresent()) {
                LifecycleStage stage = byId.get(item.id().get());
                if (!stage.getName().equals(item.name().strip())) {
                    stage.renameForSwap();
                    renamed = true;
                }
            }
        }
        if (renamed) {
            lifecycleStageRepository.flush();
        }
    }

    /**
     * Whether the id is a stage of this kind in the current tenant. Locks the stage for share, so it
     * cannot be deleted before the caller's transaction ends; callers lock stages before tenant_settings.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockStageOfKind(UUID id, StageKind kind) {
        return lifecycleStageRepository
                .findAndLockSharedById(id)
                .map(stage -> stage.getKind() == kind)
                .orElse(false);
    }

    /**
     * All stages of this kind in their order, locked for share: a save of the stages, which locks them for
     * update, waits until the caller's transaction ends. Callers lock stages before tenant_settings.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<LifecycleStage> lockStagesOfKind(StageKind kind) {
        return lifecycleStageRepository.findAndLockSharedByKind(kind);
    }

    private static LifecycleStageResponse toResponse(
            LifecycleStage stage, Optional<Boolean> inUse, Optional<Long> recordCount) {
        return new LifecycleStageResponse(
                stage.getId(),
                stage.getKind(),
                stage.getName(),
                stage.getColor(),
                stage.getPosition(),
                stage.getOutcome(),
                stage.isNeedsQuote(),
                inUse,
                recordCount,
                stage.getVersion());
    }

    /** The stages a new tenant starts with (docs/database-schema.md, lifecycle_stages). */
    @Transactional(propagation = Propagation.MANDATORY)
    public DefaultCustomerStages createDefaultStages() {
        int position = 0;
        lifecycleStageRepository.save(new LifecycleStage(StageKind.LEAD, "New", "gray", ++position, null, false));
        lifecycleStageRepository.save(new LifecycleStage(StageKind.LEAD, "Contacted", "cyan", ++position, null, false));
        lifecycleStageRepository.save(new LifecycleStage(StageKind.LEAD, "Quoted", "blue", ++position, null, true));
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.LEAD, "Negotiation", "yellow", ++position, null, false));
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.LEAD, "Won", "green", ++position, StageOutcome.WON, false));
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.LEAD, "Lost", "red", ++position, StageOutcome.LOST, false));
        lifecycleStageRepository.save(new LifecycleStage(
                StageKind.LEAD, "Disqualified", "gray", ++position, StageOutcome.DISQUALIFIED, false));

        position = 0;
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.PROJECT, "Planned", "gray", ++position, null, false));
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.PROJECT, "In progress", "blue", ++position, null, false));
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.PROJECT, "On hold", "yellow", ++position, null, false));
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.PROJECT, "Completed", "green", ++position, StageOutcome.COMPLETED, false));

        position = 0;
        UUID prospect = lifecycleStageRepository
                .save(new LifecycleStage(StageKind.CUSTOMER, "Prospect", "blue", ++position, null, false))
                .getId();
        UUID active = lifecycleStageRepository
                .save(new LifecycleStage(StageKind.CUSTOMER, "Active", "green", ++position, null, false))
                .getId();
        lifecycleStageRepository.save(new LifecycleStage(StageKind.CUSTOMER, "Past", "gray", ++position, null, false));
        return new DefaultCustomerStages(prospect, active);
    }
}
