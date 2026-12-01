package com.eyram.dev.church_project_spring.business.repositories;

import com.eyram.dev.church_project_spring.business.entities.DemandeReversement;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.enums.StatutReversement;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DemandeReversementRepository extends JpaRepository<DemandeReversement, Long> {

    @EntityGraph(attributePaths = {"paroisse"})
    Optional<DemandeReversement> findByPublicIdAndStatusDelFalse(UUID publicId);

    @EntityGraph(attributePaths = {"paroisse"})
    List<DemandeReversement> findByStatusDelFalseOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = {"paroisse"})
    List<DemandeReversement> findByStatutAndStatusDelFalseOrderByCreatedAtDesc(StatutReversement statut);

    @EntityGraph(attributePaths = {"paroisse"})
    List<DemandeReversement> findByParoisseAndStatusDelFalseOrderByCreatedAtDesc(Paroisse paroisse);
}
