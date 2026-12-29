package com.eyram.dev.church_project_spring.business.service.accounting;

import com.eyram.dev.church_project_spring.business.DTO.response.PlatformEarningsResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.PlatformEarningsResponse.*;
import com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gains de la plateforme, lus sur les paiements confirmés : la part retenue est celle enregistrée
 * le jour du paiement, un changement de tarif ne réécrit donc pas le passé. Une demande archivée
 * après paiement reste comptée. Toutes paroisses confondues : accès réservé par le contrôleur.
 */
@Service
@PlatformDatabaseScope
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PlatformEarningsService {
    private static final String EARNED =
            " FROM details_paiement p WHERE p.statut_paiement='PAYE' AND p.montant_frais_plateforme>0";
    private static final String SUM = "SELECT COALESCE(SUM(p.montant_frais_plateforme),0), COUNT(*)";
    private static final String PERIOD = " AND p.date_details_paiement>=? AND p.date_details_paiement<?";

    private final JdbcTemplate jdbc;
    private final com.eyram.dev.church_project_spring.notifications.SmsService sms;

    public PlatformEarningsResponse read(YearMonth month) {
        LocalDate today = LocalDate.now();
        YearMonth shown = month == null ? YearMonth.from(today) : month;
        var from = shown.atDay(1).atStartOfDay();
        var until = shown.plusMonths(1).atDay(1).atStartOfDay();
        var texts = sms.usage(from, until);
        return new PlatformEarningsResponse(
                shown.toString(),
                today,
                total(PERIOD, today.atStartOfDay(), today.plusDays(1).atStartOfDay()),
                total(PERIOD, from, until),
                total(""),
                jdbc.query(
                        "SELECT CAST(p.date_details_paiement AS date), SUM(p.montant_frais_plateforme), COUNT(*)"
                                + EARNED + PERIOD + " GROUP BY 1 ORDER BY 1 DESC",
                        (r, n) -> new Jour(r.getObject(1, LocalDate.class), r.getLong(2), r.getLong(3)),
                        from, until),
                jdbc.query(
                        "SELECT o.public_id, o.nom, SUM(p.montant_frais_plateforme), COUNT(*)"
                                + " FROM details_paiement p JOIN facture f ON f.id=p.facture_id"
                                + " JOIN demande d ON d.id=f.demande_id JOIN paroisse o ON o.id=d.paroisse_id"
                                + " WHERE p.statut_paiement='PAYE' AND p.montant_frais_plateforme>0" + PERIOD
                                + " GROUP BY o.public_id, o.nom ORDER BY 3 DESC, o.nom",
                        (r, n) -> new ParParoisse(r.getObject(1, UUID.class), r.getString(2), r.getLong(3), r.getLong(4)),
                        from, until),
                new Sms(texts.nombre(), texts.coutEstime()));
    }

    private Total total(String period, Object... bounds) {
        return jdbc.queryForObject(
                SUM + EARNED + period, (r, n) -> new Total(r.getLong(1), r.getLong(2)), bounds);
    }
}
