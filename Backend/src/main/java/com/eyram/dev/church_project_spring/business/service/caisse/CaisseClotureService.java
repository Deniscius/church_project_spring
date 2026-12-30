package com.eyram.dev.church_project_spring.business.service.caisse;

import static com.eyram.dev.church_project_spring.business.service.caisse.CaisseModels.*;

import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.business.entities.Demande;
import com.eyram.dev.church_project_spring.business.entities.DetailsPaiement;
import com.eyram.dev.church_project_spring.business.entities.Facture;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.enums.ModePaiement;
import com.eyram.dev.church_project_spring.business.enums.StatutDemandeEnum;
import com.eyram.dev.church_project_spring.business.enums.StatutPaiementEnum;
import com.eyram.dev.church_project_spring.business.repositories.*;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Suit les espèces du guichet jusqu'au comptable : la secrétaire compte et clôture sa caisse,
 * le comptable confirme qu'il a reçu l'argent ou renvoie la caisse à recompter.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CaisseClotureService {
    private static final ZoneId LOME = ZoneId.of("Africa/Lome");

    /** Paiements d'une paroisse encore dans la caisse de la personne qui les a reçus. */
    private static final String OUVERTS = """
            FROM details_paiement p
              JOIN type_paiement t ON t.id = p.type_paiement_id
              JOIN facture f ON f.id = p.facture_id
              JOIN demande d ON d.id = f.demande_id
            WHERE d.paroisse_id = ? AND p.caisse_cloture_id IS NULL AND p.caisse_suivie AND NOT p.status_del
              AND p.statut_paiement = 'PAYE' AND t.mode = 'ESPECES' AND p.encaisseur_user_public_id IS NOT NULL
            """;

    private final JdbcTemplate jdbc;
    private final ParoisseRepository paroisses;
    private final DemandeRepository demandes;
    private final FactureRepository factures;
    private final DetailsPaiementRepository paiements;
    private final TenantAccessService access;
    private final AuteursGuichet auteurs;
    private final AdministrativeAuditService audit;

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('treasury:read')")
    public Page page(UUID paroisseId, int page, int size) {
        if (page < 0 || page > 100_000 || size < 1 || size > 100) {
            throw new BusinessRuleException("Pagination incorrecte.");
        }
        Paroisse paroisse = paroisse(paroisseId);
        long total = jdbc.queryForObject(
                "SELECT count(*) FROM caisse_cloture WHERE paroisse_id = ? AND statut <> 'REMISE'", Long.class, paroisse.getId());
        return new Page(ouvertes(paroisse),
                jdbc.query("SELECT * FROM caisse_cloture WHERE paroisse_id = ? AND statut = 'REMISE' ORDER BY cloture_le, id",
                        CaisseClotureService::cloture, paroisse.getId()),
                jdbc.query("SELECT * FROM caisse_cloture WHERE paroisse_id = ? AND statut <> 'REMISE'"
                                + " ORDER BY cloture_le DESC, id DESC LIMIT ? OFFSET ?",
                        CaisseClotureService::cloture, paroisse.getId(), size, (long) page * size),
                total, page, size);
    }

    @PreAuthorize("hasAuthority('payment:manage')")
    public Cloture cloturer(UUID paroisseId, Comptage comptage) {
        Paroisse paroisse = verrouiller(paroisseId);
        CaisseOuverte caisse = ouvertes(paroisse).stream()
                .filter(ouverte -> ouverte.secretaireId().equals(comptage.secretaireId()))
                .findFirst()
                .orElseThrow(() -> new BusinessRuleException("Cette caisse est déjà clôturée."));
        if (!caisse.aCloturer()) {
            throw new BusinessRuleException("Seule la personne qui a reçu ces espèces peut clôturer cette caisse.");
        }
        if (caisse.attendu() != comptage.attendu()) {
            throw new BusinessRuleException("La caisse a changé pendant le comptage. Vérifiez le nouveau total avant de clôturer.");
        }
        String motif = texte(comptage.motif());
        if (comptage.compte() != caisse.attendu() && motif == null) {
            throw new BusinessRuleException("Expliquez l'écart entre le total attendu et l'argent compté.");
        }
        AuteurGuichet auteur = auteurs.courant();
        var ligne = jdbc.queryForMap("""
                        INSERT INTO caisse_cloture(paroisse_id, secretaire_public_id, secretaire_nom, cloture_par_public_id,
                          cloture_par_nom, cloture_le, premier_encaissement, dernier_encaissement, nombre, montant_attendu,
                          montant_compte, motif_ecart)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id, public_id
                        """,
                paroisse.getId(), caisse.secretaireId(), caisse.nom(), auteur.publicId(), auteur.nom(), maintenant(),
                caisse.premier(), caisse.dernier(), caisse.nombre(), caisse.attendu(), comptage.compte(),
                comptage.compte() == caisse.attendu() ? null : motif);
        int comptes = jdbc.update("UPDATE details_paiement SET caisse_cloture_id = ? WHERE id IN (SELECT p.id " + OUVERTS
                + " AND p.encaisseur_user_public_id = ?)", ligne.get("id"), paroisse.getId(), caisse.secretaireId());
        if (comptes != caisse.nombre()) {
            throw new BusinessRuleException("La caisse a changé pendant le comptage. Vérifiez le nouveau total avant de clôturer.");
        }
        UUID id = (UUID) ligne.get("public_id");
        tracer("CASH_DRAWER_CLOSED", id, paroisse, comptage.compte());
        return exiger(id, paroisse);
    }

    @PreAuthorize("hasAuthority('treasury:manage')")
    public Cloture recevoir(UUID paroisseId, UUID clotureId) {
        Paroisse paroisse = verrouiller(paroisseId);
        Cloture cloture = aTraiter(clotureId, paroisse);
        traiter(clotureId, paroisse, Statut.RECUE, null);
        tracer("CASH_DRAWER_RECEIVED", clotureId, paroisse, cloture.compte());
        return exiger(clotureId, paroisse);
    }

    /** Le compte ne correspond pas à l'argent remis : la secrétaire retrouve sa caisse et recompte. */
    @PreAuthorize("hasAuthority('treasury:manage')")
    public Cloture renvoyer(UUID paroisseId, UUID clotureId, Motif motif) {
        Paroisse paroisse = verrouiller(paroisseId);
        Cloture cloture = aTraiter(clotureId, paroisse);
        traiter(clotureId, paroisse, Statut.RENVOYEE, motif.motif().trim());
        jdbc.update("UPDATE details_paiement SET caisse_cloture_id = NULL WHERE caisse_cloture_id ="
                + " (SELECT id FROM caisse_cloture WHERE public_id = ? AND paroisse_id = ?)", clotureId, paroisse.getId());
        tracer("CASH_DRAWER_RETURNED", clotureId, paroisse, cloture.compte());
        return exiger(clotureId, paroisse);
    }

    /** Encaissement fait par erreur : la demande redevient à payer. Impossible une fois l'argent compté. */
    @PreAuthorize("hasAuthority('payment:delete')")
    public void annulerEncaissement(UUID demandeId, Motif motif) {
        Paroisse paroisse = demandes.findByPublicIdAndStatusDelFalse(demandeId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande introuvable")).getParoisse();
        verrouiller(paroisse.getPublicId());
        Demande demande = demandes.findForCashByPublicId(demandeId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande introuvable"));
        Facture facture = factures.findByDemandePublicIdAndStatusDelFalse(demandeId)
                .orElseThrow(() -> new ResourceNotFoundException("Facture introuvable pour cette demande"));
        DetailsPaiement paiement = paiements.findByFacturePublicIdAndStatusDelFalse(facture.getPublicId())
                .filter(details -> details.getStatutPaiement() == StatutPaiementEnum.PAYE
                        && details.getTypePaiement().getMode() == ModePaiement.ESPECES)
                .orElseThrow(() -> new BusinessRuleException("Aucun encaissement en espèces à annuler pour cette demande."));
        // Relu sous verrou : la caisse a pu être clôturée depuis l'ouverture de l'écran.
        if (jdbc.queryForObject("SELECT caisse_cloture_id IS NOT NULL FROM details_paiement WHERE id = ? FOR UPDATE",
                Boolean.class, paiement.getId())) {
            throw new BusinessRuleException("Cet argent est déjà compté dans une caisse clôturée. "
                    + "Le comptable doit d'abord renvoyer cette caisse.");
        }
        if (demande.getStatutDemande() == StatutDemandeEnum.TERMINEE || celebree(demande)) {
            throw new BusinessRuleException("La messe a déjà été célébrée : cet encaissement ne peut plus être annulé.");
        }
        paiement.setStatutPaiement(StatutPaiementEnum.NON_PAYE);
        paiements.save(paiement);
        facture.setStatutPaiement(StatutPaiementEnum.NON_PAYE);
        facture.setDatePaiement(null);
        factures.save(facture);
        demande.setStatutPaiement(StatutPaiementEnum.NON_PAYE);
        demandes.save(demande);
        audit.record("CASH_CANCELLED", "PAYMENT", paiement.getPublicId(), paroisse.getPublicId(),
                "montant=" + paiement.getMontant() + "; reçu par=" + paiement.getEncaisseurNom() + "; motif=" + motif.motif().trim());
    }

    private boolean celebree(Demande demande) {
        return jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM demande_date WHERE demande_id = ? AND celebre AND NOT status_del)",
                Boolean.class, demande.getId());
    }

    private List<CaisseOuverte> ouvertes(Paroisse paroisse) {
        UUID moi = access.getCurrentUser().getPublicId();
        return jdbc.query("""
                SELECT o.*, NOT EXISTS (SELECT 1 FROM users u JOIN paroisse_access a ON a.user_id = u.id
                    WHERE u.public_id = o.secretaire AND u.role = 'SECRETAIRE' AND u.is_active AND NOT u.status_del
                      AND (u.stage_fin IS NULL OR u.stage_fin >= (now() AT TIME ZONE 'Africa/Lome')::date)
                      AND a.paroisse_id = ? AND a.active AND NOT a.status_del) AS partie
                FROM (SELECT p.encaisseur_user_public_id AS secretaire, max(p.encaisseur_nom) AS nom, count(*) AS nombre,
                    sum(p.montant) AS attendu, min(p.date_details_paiement) AS premier, max(p.date_details_paiement) AS dernier
                """ + OUVERTS + " GROUP BY p.encaisseur_user_public_id) o ORDER BY o.premier",
                (row, n) -> {
                    UUID secretaire = row.getObject("secretaire", UUID.class);
                    boolean aMoi = secretaire.equals(moi);
                    boolean partie = row.getBoolean("partie");
                    return new CaisseOuverte(secretaire, row.getString("nom"), row.getInt("nombre"), row.getLong("attendu"),
                            date(row, "premier"), date(row, "dernier"), aMoi, partie, aMoi || partie);
                }, paroisse.getId(), paroisse.getId());
    }

    private Paroisse paroisse(UUID id) {
        Paroisse paroisse = paroisses.findByPublicIdAndStatusDelFalse(id)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        access.checkParoisseAccess(paroisse);
        return paroisse;
    }

    /** Une seule opération de caisse à la fois dans une paroisse. */
    private Paroisse verrouiller(UUID id) {
        Paroisse paroisse = paroisse(id);
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtext('caisse'), ?)", paroisse.getId().intValue());
        return paroisse;
    }

    private Cloture aTraiter(UUID id, Paroisse paroisse) {
        Cloture cloture = exiger(id, paroisse);
        if (cloture.statut() != Statut.REMISE) {
            throw new BusinessRuleException("Cette caisse a déjà reçu une réponse.");
        }
        return cloture;
    }

    private void traiter(UUID id, Paroisse paroisse, Statut statut, String motif) {
        AuteurGuichet auteur = auteurs.courant();
        jdbc.update("UPDATE caisse_cloture SET statut = ?, traite_par_public_id = ?, traite_par_nom = ?, traite_le = ?,"
                        + " motif_renvoi = ? WHERE public_id = ? AND paroisse_id = ?",
                statut.name(), auteur.publicId(), auteur.nom(), maintenant(), motif, id, paroisse.getId());
    }

    private Cloture exiger(UUID id, Paroisse paroisse) {
        return jdbc.query("SELECT * FROM caisse_cloture WHERE public_id = ? AND paroisse_id = ?",
                        CaisseClotureService::cloture, id, paroisse.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Caisse introuvable"));
    }

    private void tracer(String action, UUID id, Paroisse paroisse, long montant) {
        audit.record(action, "CASH_DRAWER", id, paroisse.getPublicId(), "montant=" + montant);
    }

    private static Cloture cloture(ResultSet row, int n) throws SQLException {
        long attendu = row.getLong("montant_attendu");
        long compte = row.getLong("montant_compte");
        return new Cloture(row.getObject("public_id", UUID.class), row.getObject("secretaire_public_id", UUID.class),
                row.getString("secretaire_nom"), row.getString("cloture_par_nom"), date(row, "cloture_le"),
                date(row, "premier_encaissement"), date(row, "dernier_encaissement"), row.getInt("nombre"),
                attendu, compte, compte - attendu, row.getString("motif_ecart"), Statut.valueOf(row.getString("statut")),
                row.getString("traite_par_nom"), date(row, "traite_le"), row.getString("motif_renvoi"));
    }

    private static LocalDateTime date(ResultSet row, String colonne) throws SQLException {
        return row.getObject(colonne, LocalDateTime.class);
    }

    private static LocalDateTime maintenant() {
        return LocalDateTime.now(LOME);
    }

    private static String texte(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}
