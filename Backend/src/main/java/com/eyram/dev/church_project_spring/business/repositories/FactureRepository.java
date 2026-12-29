package com.eyram.dev.church_project_spring.business.repositories;

import com.eyram.dev.church_project_spring.business.entities.Facture;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FactureRepository extends JpaRepository<Facture, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Facture f where f.publicId=:id and f.statusDel=false")
    Optional<Facture> findByPublicIdForUpdate(@Param("id") UUID id);

    @Query("select f.demande.publicId from Facture f where f.publicId=:id and f.statusDel=false")
    Optional<UUID> findDemandId(@Param("id") UUID id);

    Optional<Facture> findByPublicIdAndStatusDelFalse(UUID publicId);

    Optional<Facture> findByRefFactureAndStatusDelFalse(String refFacture);

    Optional<Facture> findByDemandePublicIdAndStatusDelFalse(UUID demandePublicId);

    @Query("select f from Facture f join f.demande d where f.statusDel=false and d.statusDel=false and d.publicId = coalesce((select x.publicId from Demande x where x.codeSuivie=:codeSuivie), (select r.demandePublicId from DesktopTrackingReference r where r.reference=:codeSuivie))")
    Optional<Facture> findByDemandeCodeSuivieAndStatusDelFalse(@Param("codeSuivie") String codeSuivie);

    List<Facture> findAllByStatusDelFalse();

    List<Facture> findByDemande_PublicIdInAndStatusDelFalse(Collection<UUID> demandePublicIds);

    @Query("""
            SELECT DISTINCT f FROM Facture f
            JOIN FETCH f.demande d
            LEFT JOIN FETCH d.typePaiement
            LEFT JOIN FETCH d.typeDemande
            LEFT JOIN FETCH d.forfaitTarif
            LEFT JOIN FETCH d.paroisse
            WHERE f.statusDel = false
              AND d.statusDel = false
              AND d.paroisse.publicId = :paroissePublicId
            ORDER BY f.createdAt DESC
            """)
    List<Facture> findByParoissePublicIdWithDemande(@Param("paroissePublicId") UUID paroissePublicId);

    @Query("""
            SELECT f FROM Facture f
            JOIN FETCH f.demande d
            LEFT JOIN FETCH d.typePaiement
            LEFT JOIN FETCH d.typeDemande
            LEFT JOIN FETCH d.forfaitTarif
            LEFT JOIN FETCH d.paroisse
            WHERE f.publicId IN :publicIds
            """)
    List<Facture> findWithDemandeByPublicIdIn(@Param("publicIds") Collection<UUID> publicIds);
}
