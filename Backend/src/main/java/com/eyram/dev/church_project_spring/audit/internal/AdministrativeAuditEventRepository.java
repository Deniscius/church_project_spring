package com.eyram.dev.church_project_spring.audit.internal;

import com.eyram.dev.church_project_spring.audit.internal.AdministrativeAuditEvent;
import org.springframework.data.repository.Repository;

import java.util.List;

public interface AdministrativeAuditEventRepository
        extends Repository<AdministrativeAuditEvent, Long> {

    <S extends AdministrativeAuditEvent> S save(S event);

    @org.springframework.data.jpa.repository.Query("""
            select e from AdministrativeAuditEvent e
            where (:action is null or e.action=:action)
              and (:parish is null or e.paroissePublicId=:parish)
              and (:actor is null or e.actorPublicId=:actor)
              and (:outcome is null or e.outcome=:outcome)
              and e.occurredAt >= :from and e.occurredAt <= :until
              and (:query = '' or lower(concat(coalesce(e.actorName,''), ' ', coalesce(e.actorUsername,''), ' ', coalesce(e.details,''), ' ', e.targetType)) like lower(concat('%', :query, '%')))
            """)
    org.springframework.data.domain.Page<AdministrativeAuditEvent> search(
            @org.springframework.data.repository.query.Param("action") String action,
            @org.springframework.data.repository.query.Param("parish") java.util.UUID parish,
            @org.springframework.data.repository.query.Param("actor") java.util.UUID actor,
            @org.springframework.data.repository.query.Param("outcome") String outcome,
            @org.springframework.data.repository.query.Param("from") java.time.LocalDateTime from,
            @org.springframework.data.repository.query.Param("until") java.time.LocalDateTime until,
            @org.springframework.data.repository.query.Param("query") String query,
            org.springframework.data.domain.Pageable pageable);

    org.springframework.data.domain.Page<AdministrativeAuditEvent> findByParoissePublicIdAndOutcomeAndActionIn(
            java.util.UUID parish, String outcome, java.util.Collection<String> actions,
            org.springframework.data.domain.Pageable pageable);

    List<AdministrativeAuditEvent> findTop200ByOrderByOccurredAtDesc();
}
