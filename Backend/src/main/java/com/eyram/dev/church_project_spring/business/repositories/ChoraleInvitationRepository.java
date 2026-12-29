package com.eyram.dev.church_project_spring.business.repositories;

import com.eyram.dev.church_project_spring.business.entities.ChoraleInvitation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ChoraleInvitationRepository extends JpaRepository<ChoraleInvitation, Long> {
    Optional<ChoraleInvitation> findByTokenHashAndStatusDelFalse(String tokenHash);

    record Link(Long choraleId, LocalDateTime linkedAt) {}

    @Query("select new com.eyram.dev.church_project_spring.business.repositories.ChoraleInvitationRepository$Link(i.chorale.id, max(i.usedAt)) "
            + "from ChoraleInvitation i where i.chorale.id in :ids and i.usedAt is not null group by i.chorale.id")
    List<Link> findLinks(@Param("ids") Collection<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from ChoraleInvitation i where i.tokenHash = :hash and i.statusDel = false")
    Optional<ChoraleInvitation> findForUpdateByTokenHash(@Param("hash") String hash);
}
