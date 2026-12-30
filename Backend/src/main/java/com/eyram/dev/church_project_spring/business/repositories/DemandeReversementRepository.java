package com.eyram.dev.church_project_spring.business.repositories;

import com.eyram.dev.church_project_spring.business.entities.DemandeReversement;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.enums.StatutReversement;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DemandeReversementRepository extends JpaRepository<DemandeReversement, Long> {

    /** Une seule décision à la fois : un virement ne peut pas être payé et rejeté en même temps. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM DemandeReversement d WHERE d.publicId = :publicId AND d.statusDel = false")
    Optional<DemandeReversement> findByPublicIdForUpdate(@Param("publicId") UUID publicId);

    @EntityGraph(attributePaths = {"paroisse"})
    Optional<DemandeReversement> findByPublicIdAndStatusDelFalse(UUID publicId);

    @EntityGraph(attributePaths = {"paroisse"})
    List<DemandeReversement> findByStatusDelFalseOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = {"paroisse"})
    List<DemandeReversement> findByStatutAndStatusDelFalseOrderByCreatedAtDesc(StatutReversement statut);

    @EntityGraph(attributePaths = {"paroisse"})
    List<DemandeReversement> findByParoisseAndStatusDelFalseOrderByCreatedAtDesc(Paroisse paroisse);
}
