package nz.co.fernwork.crm.settings.serviceitem;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import nz.co.fernwork.crm.settings.serviceitem.dto.CreateServiceItemRequest;
import nz.co.fernwork.crm.settings.serviceitem.dto.ServiceItemResponse;
import nz.co.fernwork.crm.settings.serviceitem.dto.UpdateServiceItemRequest;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Manages the price list of the current tenant. */
@Service
public class ServiceItemService {

    private final ServiceItemRepository serviceItemRepository;
    private final ServiceItemUsage serviceItemUsage;
    private final ServiceItemQueries serviceItemQueries;
    private final CurrentUser currentUser;
    private final Clock clock;

    ServiceItemService(
            ServiceItemRepository serviceItemRepository,
            ServiceItemUsage serviceItemUsage,
            ServiceItemQueries serviceItemQueries,
            CurrentUser currentUser,
            Clock clock) {
        this.serviceItemRepository = serviceItemRepository;
        this.serviceItemUsage = serviceItemUsage;
        this.serviceItemQueries = serviceItemQueries;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** The services as ServiceItemQueries.list finds them. Whether one is in use only settings managers get. */
    @Transactional(readOnly = true)
    public PageResponse<ServiceItemResponse> list(Optional<Boolean> active, Optional<String> search, PageParams page) {
        CurrentMember member = currentUser.requireMember();
        PageResponse<ServiceItemRow> rows = serviceItemQueries.list(active, search, page);
        Map<UUID, Long> counts = member.may(Permission.MANAGE_SETTINGS)
                ? serviceItemUsage.countLines(
                        member.tenantId(),
                        rows.items().stream().map(ServiceItemRow::id).toList())
                : Map.of();
        List<ServiceItemResponse> responses = rows.items().stream()
                .map(row -> toResponse(row, counts.getOrDefault(row.id(), 0L), member))
                .toList();
        return new PageResponse<>(responses, rows.page(), rows.pageSize(), rows.total());
    }

    @Transactional
    public ServiceItemResponse create(CreateServiceItemRequest request) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        String name = request.name().strip();
        if (serviceItemRepository.existsByName(name)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        ServiceItem created =
                serviceItemRepository.save(new ServiceItem(name, clean(request.unit()), request.unitPrice()));
        serviceItemRepository.flush();
        return toResponse(serviceItemQueries.findRow(created.getId()), 0L, member);
    }

    @Transactional
    public ServiceItemResponse update(UUID id, UpdateServiceItemRequest request) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        ServiceItem existing =
                serviceItemRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        existing.checkVersion(request.version());
        String name = request.name().strip();
        if (serviceItemRepository.existsByNameOtherThan(name, id)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        existing.change(name, clean(request.unit()), request.unitPrice(), request.active());
        serviceItemRepository.flush();
        long used = serviceItemUsage.countLines(member.tenantId(), List.of(id)).getOrDefault(id, 0L);
        return toResponse(serviceItemQueries.findRow(id), used, member);
    }

    /** One in use can only be hidden. The row is locked first, so no line can link to it meanwhile. */
    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        ServiceItem existing =
                serviceItemRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!serviceItemUsage.countLines(member.tenantId(), List.of(id)).isEmpty()) {
            throw new CrmException(ErrorCode.IN_USE);
        }
        existing.delete(clock.instant());
    }

    /**
     * Locks the given services of the tenant for share, before lines link to them, and tells which are
     * shown. An id that is not a service of the tenant is missing from the result.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<UUID, Boolean> lockForLines(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return serviceItemRepository.findAndLockSharedByIds(ids).stream()
                .collect(Collectors.toMap(ServiceItem::getId, ServiceItem::isActive));
    }

    /** Stripped; blank or left out is null, the column value for none. */
    private static String clean(Optional<String> value) {
        return Objects.requireNonNullElse(value, Optional.<String>empty())
                .map(String::strip)
                .filter(text -> !text.isEmpty())
                .orElse(null);
    }

    private static ServiceItemResponse toResponse(ServiceItemRow row, long count, CurrentMember member) {
        boolean manager = member.may(Permission.MANAGE_SETTINGS);
        return new ServiceItemResponse(
                row.id(),
                row.name(),
                Optional.ofNullable(row.unit()),
                row.unitPrice(),
                row.active(),
                manager ? Optional.of(count > 0) : Optional.empty(),
                manager ? Optional.of(count) : Optional.empty(),
                row.version());
    }
}
