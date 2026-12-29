package com.eyram.dev.church_project_spring.business.repositories;

import com.eyram.dev.church_project_spring.shared.PageResponse;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

/** Liste des factures d'une paroisse : filtre, compte et totalise dans PostgreSQL. */
@Repository
@RequiredArgsConstructor
public class FactureListeRepository {
    public record Totaux(long revientParoisse, long resteAPayer) {
    }

    private static final String FROM = """
            FROM facture f JOIN demande d ON d.id = f.demande_id
              LEFT JOIN details_paiement p ON p.facture_id = f.id AND p.status_del = false
            WHERE d.paroisse_id = :paroisse AND f.status_del = false AND d.status_del = false""";

    private final NamedParameterJdbcTemplate jdbc;

    /** {@code payees} : vrai, faux, ou nul pour toutes. */
    public PageResponse<UUID> find(long paroisse, Boolean payees, String recherche, int page, int size) {
        String texte = recherche == null ? "" : recherche.trim().toLowerCase(Locale.ROOT).replaceAll("[%_\\\\]", "");
        StringBuilder where = new StringBuilder(FROM);
        if (payees != null) where.append(payees ? " AND f.statut_paiement = 'PAYE'" : " AND f.statut_paiement <> 'PAYE'");
        if (StringUtils.hasText(texte)) {
            where.append("\n").append("""
                    AND (LOWER(f.ref_facture) LIKE :texte OR LOWER(d.code_suivie) LIKE :texte
                      OR LOWER(CONCAT_WS(' ', d.prenom_fidele, d.nom_fidele)) LIKE :texte
                      OR LOWER(CONCAT_WS(' ', d.nom_fidele, d.prenom_fidele)) LIKE :texte
                      OR LOWER(d.intention) LIKE :texte OR LOWER(p.id_transaction) LIKE :texte)""");
        }
        MapSqlParameterSource params = new MapSqlParameterSource("paroisse", paroisse)
                .addValue("texte", "%" + texte + "%")
                .addValue("limit", size)
                .addValue("offset", (long) page * size);
        Long total = jdbc.queryForObject("SELECT count(DISTINCT f.id) " + where, params, Long.class);
        return PageResponse.of(
                jdbc.query("SELECT f.public_id " + where
                                + " GROUP BY f.id ORDER BY f.created_at DESC, f.id DESC LIMIT :limit OFFSET :offset",
                        params, (row, n) -> row.getObject(1, UUID.class)),
                page, size, total == null ? 0 : total);
    }

    public Totaux totaux(long paroisse) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(p.montant_net) FILTER (WHERE f.statut_paiement = 'PAYE'), 0),
                  COALESCE(SUM(f.montant) FILTER (WHERE f.statut_paiement <> 'PAYE'), 0)
                """ + FROM, new MapSqlParameterSource("paroisse", paroisse),
                (row, n) -> new Totaux(row.getLong(1), row.getLong(2)));
    }
}
