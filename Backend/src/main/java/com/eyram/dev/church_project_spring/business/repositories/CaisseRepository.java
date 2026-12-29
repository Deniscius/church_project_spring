package com.eyram.dev.church_project_spring.business.repositories;

import com.eyram.dev.church_project_spring.business.DTO.response.CaisseEncaissementResponse;
import com.eyram.dev.church_project_spring.business.utils.FideleNameUtils;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Espèces reçues au guichet : PostgreSQL filtre, compte et additionne ; le serveur ne lit que la page affichée. */
@Repository
@RequiredArgsConstructor
public class CaisseRepository {
    /** {@code trouves} : lignes qui correspondent à la recherche ; {@code nombre} : toutes les lignes. */
    public record Totaux(int total, int jour, int mois, int nombre, long trouves) {
    }

    private static final String FROM = """
            FROM details_paiement p
              JOIN type_paiement t ON t.id = p.type_paiement_id
              JOIN facture f ON f.id = p.facture_id
              JOIN demande d ON d.id = f.demande_id
            WHERE d.paroisse_id = :paroisse AND p.status_del = false
              AND p.statut_paiement = 'PAYE' AND t.mode = 'ESPECES'
            """;

    private static final String TROUVE = """
            (:texte = '%%' OR LOWER(d.code_suivie) LIKE :texte OR LOWER(p.encaisseur_nom) LIKE :texte
              OR LOWER(CONCAT_WS(' ', d.prenom_fidele, d.nom_fidele)) LIKE :texte
              OR LOWER(CONCAT_WS(' ', d.nom_fidele, d.prenom_fidele)) LIKE :texte
              OR LOWER(d.intention) LIKE :texte OR CAST(p.montant AS text) LIKE :texte)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public Totaux totaux(long paroisse, String recherche, LocalDate jour) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(p.montant), 0),
                  COALESCE(SUM(p.montant) FILTER (WHERE p.date_details_paiement >= :jour AND p.date_details_paiement < :lendemain), 0),
                  COALESCE(SUM(p.montant) FILTER (WHERE p.date_details_paiement >= :mois AND p.date_details_paiement < :moisSuivant), 0),
                  COUNT(*),
                """ + " COUNT(*) FILTER (WHERE " + TROUVE + ") " + FROM,
                params(paroisse, recherche)
                        .addValue("jour", jour.atStartOfDay())
                        .addValue("lendemain", jour.plusDays(1).atStartOfDay())
                        .addValue("mois", jour.withDayOfMonth(1).atStartOfDay())
                        .addValue("moisSuivant", jour.withDayOfMonth(1).plusMonths(1).atStartOfDay()),
                (row, n) -> new Totaux(row.getInt(1), row.getInt(2), row.getInt(3), row.getInt(4), row.getLong(5)));
    }

    /** {@code limite} nulle : tout l'historique. */
    public List<CaisseEncaissementResponse> lignes(long paroisse, String recherche, Integer limite, long debut) {
        return jdbc.query("""
                SELECT p.public_id, p.date_details_paiement, p.montant, d.code_suivie, d.intention,
                  d.prenom_fidele, d.nom_fidele, f.ref_facture, p.id_transaction, p.encaisseur_nom
                """ + FROM + " AND " + TROUVE
                        + " ORDER BY p.date_details_paiement DESC, p.id DESC LIMIT CAST(:limite AS integer) OFFSET :debut",
                params(paroisse, recherche).addValue("limite", limite).addValue("debut", debut),
                (row, n) -> new CaisseEncaissementResponse(
                        row.getObject(1, UUID.class),
                        row.getTimestamp(2).toLocalDateTime(),
                        row.getInt(3),
                        row.getString(4),
                        row.getString(5),
                        FideleNameUtils.format(row.getString(6), row.getString(7)),
                        row.getString(8),
                        row.getString(9),
                        row.getString(10)));
    }

    private static MapSqlParameterSource params(long paroisse, String recherche) {
        String texte = recherche == null ? "" : recherche.trim().toLowerCase(Locale.ROOT).replaceAll("[%_\\\\]", "");
        return new MapSqlParameterSource("paroisse", paroisse).addValue("texte", "%" + texte + "%");
    }
}
