package com.eyram.dev.church_project_spring.business.repositories;

import com.eyram.dev.church_project_spring.business.enums.ModePaiement;
import com.eyram.dev.church_project_spring.business.enums.StatutDemandeEnum;
import com.eyram.dev.church_project_spring.business.enums.StatutPaiementEnum;
import com.eyram.dev.church_project_spring.business.enums.VueDemandesEnum;
import com.eyram.dev.church_project_spring.shared.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

/**
 * Listes du secrétariat : filtre, compte et trie dans PostgreSQL, puis renvoie les seuls
 * identifiants de la page. Les filtres Hibernate ne s'appliquent pas au JDBC : la paroisse
 * et l'archivage font toujours partie de la condition.
 */
@Repository
@RequiredArgsConstructor
public class DemandeListeRepository {

    public record Filtre(
            VueDemandesEnum vue,
            StatutDemandeEnum statut,
            StatutPaiementEnum paiement,
            ModePaiement mode,
            String recherche
    ) {
        public static Filtre vue(VueDemandesEnum vue) {
            return new Filtre(vue, null, null, null, null);
        }
    }

    private static final String HEURE = """
            COALESCE(dd.heure_personnalisee, dh.heure_celebration,
                d.heure_personnalisee, h.heure_celebration, TIME '00:00:00')""";

    private static final String DATES = """
            demande_date dd
              LEFT JOIN horaire dh ON dh.id = dd.horaire_id
              LEFT JOIN horaire h ON h.id = d.horaire_id
            WHERE dd.demande_id = d.id AND dd.status_del = false""";

    /** Même définition que l'accueil : première messe entre maintenant et la limite de rappel. */
    private static final String MESSE_PROCHE = "EXISTS (SELECT 1 FROM " + DATES
            + " AND dd.ordre = 1 AND (dd.date_celebration + " + HEURE + ") BETWEEN :maintenant AND :limite)";

    private static final String A_CELEBRER = "EXISTS (SELECT 1 FROM " + DATES
            + " AND dd.celebre = false AND dd.date_celebration >= :aujourdhui)";

    private static final String PROCHAINE_MESSE = "(SELECT MIN(dd.date_celebration + " + HEURE + ") FROM " + DATES
            + " AND dd.celebre = false AND dd.date_celebration >= :aujourdhui)";

    private static final String DATE_PAIEMENT = """
            (SELECT MAX(p.date_details_paiement) FROM facture f
              JOIN details_paiement p ON p.facture_id = f.id AND p.status_del = false
              WHERE f.demande_id = d.id AND f.status_del = false)""";

    private final NamedParameterJdbcTemplate jdbc;

    public PageResponse<UUID> find(
            long paroisseId, Filtre filtre, LocalDateTime maintenant, LocalDateTime limite, int page, int size) {
        MapSqlParameterSource params = params(paroisseId, filtre, maintenant, limite)
                .addValue("limit", size)
                .addValue("offset", (long) page * size);
        String where = where(filtre);
        Long total = jdbc.queryForObject("SELECT count(*) " + where, params, Long.class);
        return PageResponse.of(
                jdbc.query(
                        "SELECT d.public_id " + where + " ORDER BY " + ordre(filtre) + " LIMIT :limit OFFSET :offset",
                        params,
                        (row, n) -> row.getObject("public_id", UUID.class)),
                page, size, total == null ? 0 : total);
    }

    /** Recherche de la plateforme, toutes paroisses confondues : l'appelant a vérifié le droit. */
    public PageResponse<UUID> findPlatform(String recherche, boolean archives, int page, int size) {
        String where = "FROM demande d WHERE " + (archives ? "true" : "d.status_del = false") + texte(recherche);
        MapSqlParameterSource params = texteParams(recherche)
                .addValue("limit", size)
                .addValue("offset", (long) page * size);
        Long total = jdbc.queryForObject("SELECT count(*) " + where, params, Long.class);
        return PageResponse.of(
                jdbc.query(
                        "SELECT d.public_id " + where + " ORDER BY d.created_at DESC, d.id DESC LIMIT :limit OFFSET :offset",
                        params,
                        (row, n) -> row.getObject("public_id", UUID.class)),
                page, size, total == null ? 0 : total);
    }

    public long count(long paroisseId, Filtre filtre, LocalDateTime maintenant, LocalDateTime limite) {
        Long total = jdbc.queryForObject(
                "SELECT count(*) " + where(filtre), params(paroisseId, filtre, maintenant, limite), Long.class);
        return total == null ? 0 : total;
    }

    private static String where(Filtre filtre) {
        StringBuilder sql = new StringBuilder("FROM demande d WHERE d.paroisse_id = :paroisseId AND d.status_del = ")
                .append(filtre.vue() == VueDemandesEnum.ARCHIVEES);
        if (filtre.vue() == VueDemandesEnum.A_TRAITER) {
            sql.append(" AND (d.statut_demande = 'EN_ATTENTE' OR (d.statut_demande = 'VALIDEE'")
                    .append(" AND d.statut_paiement <> 'PAYE' AND ").append(MESSE_PROCHE).append("))");
        } else if (filtre.vue() == VueDemandesEnum.A_VENIR) {
            sql.append(" AND d.statut_demande IN ('EN_ATTENTE', 'VALIDEE') AND ").append(A_CELEBRER);
        }
        if (filtre.statut() != null) {
            sql.append(" AND d.statut_demande = :statut");
        }
        if (filtre.paiement() != null) {
            sql.append(" AND d.statut_paiement = :paiement");
        }
        if (filtre.mode() != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM type_paiement tp WHERE tp.id = d.type_paiement_id AND tp.mode = :mode)");
        }
        return sql.append(texte(filtre.recherche())).toString();
    }

    /** Code de suivi, nom, téléphone ou référence de paiement. */
    private static String texte(String recherche) {
        if (!StringUtils.hasText(recherche)) {
            return "";
        }
        StringBuilder sql = new StringBuilder(" ").append("""
                    AND (LOWER(d.code_suivie) LIKE :texte
                     OR LOWER(CONCAT_WS(' ', d.prenom_fidele, d.nom_fidele)) LIKE :texte
                     OR LOWER(CONCAT_WS(' ', d.nom_fidele, d.prenom_fidele)) LIKE :texte
                     OR EXISTS (SELECT 1 FROM desktop_tracking_reference r
                          WHERE r.demande_public_id = d.public_id AND LOWER(r.reference) LIKE :texte)
                     OR EXISTS (SELECT 1 FROM facture f JOIN details_paiement p ON p.facture_id = f.id
                          WHERE f.demande_id = d.id AND LOWER(p.id_transaction) LIKE :texte)""");
        if (chiffres(recherche).length() >= 4) {
            sql.append(" OR d.tel_fidele LIKE :telephone");
        }
        return sql.append(")").toString();
    }

    private static String ordre(Filtre filtre) {
        if (filtre.vue() == VueDemandesEnum.A_TRAITER || filtre.vue() == VueDemandesEnum.A_VENIR) {
            return PROCHAINE_MESSE + " ASC NULLS LAST, d.id ASC";
        }
        if (filtre.vue() == VueDemandesEnum.ARCHIVEES) {
            return "d.deleted_at DESC NULLS LAST, d.id DESC";
        }
        if (filtre.paiement() == StatutPaiementEnum.PAYE) {
            return DATE_PAIEMENT + " DESC NULLS LAST, d.id DESC";
        }
        return "d.created_at DESC, d.id DESC";
    }

    private static MapSqlParameterSource params(
            long paroisseId, Filtre filtre, LocalDateTime maintenant, LocalDateTime limite) {
        return texteParams(filtre.recherche())
                .addValue("paroisseId", paroisseId)
                .addValue("maintenant", maintenant)
                .addValue("limite", limite)
                .addValue("aujourdhui", maintenant.toLocalDate())
                .addValue("statut", nom(filtre.statut()))
                .addValue("paiement", nom(filtre.paiement()))
                .addValue("mode", nom(filtre.mode()));
    }

    private static MapSqlParameterSource texteParams(String saisie) {
        String recherche = saisie == null ? "" : saisie.trim().toLowerCase(Locale.ROOT);
        return new MapSqlParameterSource()
                .addValue("texte", "%" + recherche.replaceAll("[%_\\\\]", "") + "%")
                .addValue("telephone", "%" + chiffres(recherche) + "%");
    }

    private static String chiffres(String recherche) {
        return recherche.replaceAll("\\D", "");
    }

    private static String nom(Enum<?> valeur) {
        return valeur == null ? null : valeur.name();
    }
}
