package com.eyram.dev.church_project_spring.business.service;

import com.eyram.dev.church_project_spring.audit.AdministrativeAuditEventResponse;
import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.business.DTO.response.ParishHistoryLine;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Ce qui s'est passé dans une paroisse : qui, quoi, quand.
 * Lit le journal protégé, sans jamais renvoyer ses détails techniques ni ses textes libres.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ParishHistoryService {

    public enum Theme { TOUT, ARGENT, DEMANDES, EQUIPE, REGLAGES }

    private static final Pattern AMOUNT = Pattern.compile("(?:^|; )montant=(\\d+)");
    private static final Pattern MEMBER = Pattern.compile("(?:^|; )user=([0-9a-f-]{36})");
    private static final Set<String> BY_PLATFORM = Set.of("PAYOUT_PAID", "PAYOUT_REJECTED");

    private static final Map<Theme, List<String>> ACTIONS = Map.of(
            Theme.ARGENT, List.of("PAYOUT_REQUESTED", "PAYOUT_PAID", "PAYOUT_REJECTED", "PARISH_BANK_ACCOUNT_CHANGED",
                    "CASH_COLLECTED", "CASH_CANCELLED", "CASH_DRAWER_CLOSED", "CASH_DRAWER_RECEIVED",
                    "CASH_DRAWER_RETURNED", "ONLINE_PAYMENT_CONFIRMED", "PAYMENT_CREATED", "PAYMENT_UPDATED", "PAYMENT_DELETED",
                    "COLLECTION_CREATED", "COLLECTION_UPDATED", "COLLECTION_SUBMITTED", "COLLECTION_VALIDATED",
                    "COLLECTION_RETURNED", "COLLECTION_CANCELLED", "COLLECTION_REVERSED", "COLLECTION_MONTH_CLOSED"),
            Theme.DEMANDES, List.of("DEMAND_CREATED", "DEMAND_UPDATED", "DEMAND_INTENTION_UPDATED",
                    "DEMAND_PAYMENT_MODE_CHANGED", "DEMAND_VALIDATION_UPDATED", "DEMAND_CANCELLED"),
            Theme.EQUIPE, List.of("PARISH_ACCESS_GRANTED", "PARISH_ACCESS_UPDATED", "PARISH_ACCESS_REVOKED"),
            Theme.REGLAGES, Stream.of("HORAIRE", "TYPE_DEMANDE", "FORFAIT_TARIF")
                    .flatMap(table -> Stream.of("INSERT", "UPDATE", "DELETE").map(verb -> "DB_" + verb + "_" + table))
                    .toList());

    private final AdministrativeAuditService auditService;
    private final ParoisseRepository paroisseRepository;
    private final TenantAccessService tenantAccessService;
    private final UserRepository userRepository;

    public PageResponse<ParishHistoryLine> read(UUID parishId, Theme theme, int page, int size) {
        Paroisse parish = paroisseRepository.findByPublicIdAndStatusDelFalse(parishId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        tenantAccessService.checkParoisseAccess(parish);

        List<String> actions = theme == Theme.TOUT
                ? ACTIONS.values().stream().flatMap(List::stream).toList()
                : ACTIONS.get(theme);
        var events = auditService.parishActions(parish.getPublicId(), actions, page, size);
        Map<UUID, String> names = new HashMap<>();
        return PageResponse.of(events.content().stream().map(event -> line(event, names)).toList(),
                page, size, events.totalElements());
    }

    private ParishHistoryLine line(AdministrativeAuditEventResponse event, Map<UUID, String> names) {
        String author = BY_PLATFORM.contains(event.action()) ? "Équipe Missanye"
                : event.actorPublicId() == null ? null
                : names.computeIfAbsent(event.actorPublicId(), id -> memberName(id, event.actorName()));
        UUID member = member(event);
        Long amount = amount(event.details());
        Long before = null;
        if (event.action().endsWith("_FORFAIT_TARIF")) {
            before = price(event.changes(), "before");
            amount = price(event.changes(), "after");
        }
        return new ParishHistoryLine(event.publicId(), event.action(), event.occurredAt(), author, event.targetPublicId(),
                member == null ? null : names.computeIfAbsent(member, id -> memberName(id, null)), amount, before);
    }

    private static UUID member(AdministrativeAuditEventResponse event) {
        if (!event.action().startsWith("PARISH_ACCESS_")) {
            return null;
        }
        if ("USER".equals(event.targetType())) {
            return event.targetPublicId();
        }
        Matcher found = MEMBER.matcher(event.details() == null ? "" : event.details());
        return found.find() ? UUID.fromString(found.group(1)) : null;
    }

    private String memberName(UUID id, String fallback) {
        return userRepository.findByPublicId(id).map(ParishHistoryService::fullName).orElse(fallback);
    }

    private static String fullName(User user) {
        return (user.getPrenom() + " " + user.getNom()).trim();
    }

    private static Long amount(String details) {
        Matcher found = AMOUNT.matcher(details == null ? "" : details);
        return found.find() ? Long.valueOf(found.group(1)) : null;
    }

    private static Long price(Map<String, Object> changes, String side) {
        return changes != null && changes.get(side) instanceof Map<?, ?> values
                && values.get("montant_forfait") instanceof Number price ? price.longValue() : null;
    }
}
