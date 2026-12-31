package com.eyram.dev.church_project_spring.audit;

import com.eyram.dev.church_project_spring.shared.PageResponse;

import com.eyram.dev.church_project_spring.audit.AdministrativeAuditEventResponse;
import com.eyram.dev.church_project_spring.audit.internal.AdministrativeAuditEvent;
import com.eyram.dev.church_project_spring.audit.internal.AdministrativeAuditEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdministrativeAuditService {

    public static final String REGISTRATION_APPROVED = "PARISH_REGISTRATION_APPROVED";
    public static final String REGISTRATION_REJECTED = "PARISH_REGISTRATION_REJECTED";
    public static final String SUBSCRIPTION_MANUALLY_ACTIVATED = "SUBSCRIPTION_MANUALLY_ACTIVATED";
    public static final String SUBSCRIPTION_EXTENDED = "SUBSCRIPTION_EXTENDED";
    public static final String SUBSCRIPTION_PENDING_CANCELLED = "SUBSCRIPTION_PENDING_CANCELLED";
    public static final String SUBSCRIPTION_TERMINATED = "SUBSCRIPTION_TERMINATED";

    public static final String DEMAND_CANCELLED = "DEMAND_CANCELLED";
    public static final String USER_PASSWORD_CHANGED = "USER_PASSWORD_CHANGED";
    public static final String USER_CREATED = "USER_CREATED";
    public static final String USER_UPDATED = "USER_UPDATED";
    public static final String USER_DELETED = "USER_DELETED";
    public static final String PARISH_ACCESS_GRANTED = "PARISH_ACCESS_GRANTED";
    public static final String PARISH_ACCESS_UPDATED = "PARISH_ACCESS_UPDATED";
    public static final String PARISH_ACCESS_REVOKED = "PARISH_ACCESS_REVOKED";
    public static final String PARISH_BANK_ACCOUNT_CHANGED = "PARISH_BANK_ACCOUNT_CHANGED";
    public static final String PARISH_LITURGY_FOLLOW_UP = "PARISH_LITURGY_FOLLOW_UP";
    public static final String PARISH_LIFE_OPENED = "PARISH_LIFE_OPENED";
    public static final String PARISH_CATECHISM_OPENED = "PARISH_CATECHISM_OPENED";
    public static final String PAYOUT_REQUESTED = "PAYOUT_REQUESTED";
    public static final String PAYOUT_PAID = "PAYOUT_PAID";
    public static final String PAYOUT_REJECTED = "PAYOUT_REJECTED";

    private final AdministrativeAuditEventRepository repository;

    @Transactional
    public void record(
            String action,
            String targetType,
            UUID targetPublicId,
            UUID paroissePublicId,
            String details
    ) {
        AdministrativeAuditEvent event = new AdministrativeAuditEvent();
        event.setAction(requireText(action, "Action d'audit requise", 80));
        event.setTargetType(requireText(targetType, "Type de cible requis", 60));
        if (targetPublicId == null) {
            throw new IllegalArgumentException("Identifiant de cible requis");
        }
        event.setTargetPublicId(targetPublicId);
        event.setParoissePublicId(paroissePublicId);
        event.setDetails(clean(details, 500));
        String requestId = org.slf4j.MDC.get("requestId");
        if (requestId != null) event.setRequestId(UUID.fromString(requestId));
        boolean denied = "ACCESS_DENIED".equals(action) || "AUTHENTICATION_FAILED".equals(action);
        event.setOutcome(denied ? "DENIED" : "SUCCESS");

        var authentication = SecurityContextHolder.getContext().getAuthentication();
        Object principal = authentication != null ? authentication.getPrincipal() : null;
        if (principal instanceof AuditPrincipal user) {
            event.setActorPublicId(user.getPublicId());
            event.setActorUsername(cleanOrDefault(user.getUsername(), "unknown", 100));
            event.setActorName(cleanOrDefault(user.getFullName(), user.getUsername(), 160));
        } else {
            event.setActorUsername(denied || requestId != null ? "ANONYMOUS" : "SYSTEM");
            event.setActorName(denied || requestId != null ? "Visiteur non authentifié" : "Système");
        }

        repository.save(event);
    }

    @Transactional(readOnly = true)
    public List<AdministrativeAuditEventResponse> listRecent() {
        return repository.findTop200ByOrderByOccurredAtDesc()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public com.eyram.dev.church_project_spring.shared.PageResponse<AdministrativeAuditEventResponse> search(
            int page, int size, String action, UUID parish, UUID actor, String outcome,
            java.time.LocalDateTime from, java.time.LocalDateTime until, String query) {
        if (page < 0 || page > 10000 || size < 1 || size > 1000)
            throw new IllegalArgumentException("Pagination d'audit invalide");
        if (query != null && query.length() > 120) throw new IllegalArgumentException("Recherche trop longue");
        if (action != null && action.length() > 80) throw new IllegalArgumentException("Action invalide");
        if (outcome != null && !java.util.Set.of("SUCCESS", "DENIED").contains(outcome))
            throw new IllegalArgumentException("Résultat d'audit invalide");
        var start = from == null ? java.time.LocalDateTime.of(1970,1,1,0,0) : from;
        var end = until == null ? java.time.LocalDateTime.now() : until;
        if (start.isAfter(end)) throw new IllegalArgumentException("Période invalide");
        var result = repository.search(action, parish, actor, outcome, start, end,
                query == null ? "" : query.strip(),
                org.springframework.data.domain.PageRequest.of(page, size,
                        org.springframework.data.domain.Sort.by("occurredAt", "id").descending()));
        return com.eyram.dev.church_project_spring.shared.PageResponse.of(
                result.getContent().stream().map(this::toResponse).toList(),page,size,result.getTotalElements());
    }

    /** Actions abouties d'une seule paroisse, parmi celles demandées, de la plus récente à la plus ancienne. */
    @Transactional(readOnly = true)
    public PageResponse<AdministrativeAuditEventResponse> parishActions(
            UUID parish, java.util.Collection<String> actions, int page, int size) {
        if (parish == null || actions.isEmpty()) throw new IllegalArgumentException("Paroisse et actions requises");
        if (page < 0 || page > 10000 || size < 1 || size > 100)
            throw new IllegalArgumentException("Pagination d'audit invalide");
        var result = repository.findByParoissePublicIdAndOutcomeAndActionIn(parish, "SUCCESS", actions,
                org.springframework.data.domain.PageRequest.of(page, size,
                        org.springframework.data.domain.Sort.by("occurredAt", "id").descending()));
        return PageResponse.of(
                result.getContent().stream().map(this::toResponse).toList(), page, size, result.getTotalElements());
    }

    private AdministrativeAuditEventResponse toResponse(AdministrativeAuditEvent event) {
        return new AdministrativeAuditEventResponse(
                event.getPublicId(),
                event.getAction(),
                event.getTargetType(),
                event.getTargetPublicId(),
                event.getParoissePublicId(),
                event.getActorPublicId(),
                event.getActorUsername(),
                event.getActorName(),
                event.getDetails(),
                event.getOccurredAt(),
                event.getRequestId(),
                event.getOutcome(),
                event.getChanges()
        );
    }

    private static String requireText(String value, String message, int maxLength) {
        String cleaned = clean(value, maxLength);
        if (!StringUtils.hasText(cleaned)) {
            throw new IllegalArgumentException(message);
        }
        return cleaned;
    }

    private static String cleanOrDefault(String value, String fallback, int maxLength) {
        String cleaned = clean(value, maxLength);
        return StringUtils.hasText(cleaned) ? cleaned : clean(fallback, maxLength);
    }

    private static String clean(String value, int maxLength) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String cleaned = value.trim().replaceAll("[\\r\\n\\t]+", " ");
        return cleaned.length() <= maxLength ? cleaned : cleaned.substring(0, maxLength);
    }
}
