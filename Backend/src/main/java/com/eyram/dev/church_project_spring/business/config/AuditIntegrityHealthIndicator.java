package com.eyram.dev.church_project_spring.business.config;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.health.contributor.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component("auditIntegrity")
@RequiredArgsConstructor
public class AuditIntegrityHealthIndicator implements HealthIndicator {
    private final JdbcTemplate jdbc;
    private final RuntimeDatabaseRoleGuard roleGuard;
    private final com.eyram.dev.church_project_spring.shared.DatabaseRest rest;
    private volatile Health last;

    /** Base au repos : on redonne la dernière réponse au lieu de la réveiller. */
    @Override public Health health() {
        if (last == null || rest.awake()) last = check();
        return last;
    }

    private Health check() {
        try {
            roleGuard.afterSingletonsInstantiated();
            Boolean intact=jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid
                        JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public'
                        AND c.relname='administrative_audit_event' AND t.tgname='administrative_audit_append_only'
                        AND t.tgenabled='A')
                      AND (SELECT count(*)=2 FROM pg_policies WHERE schemaname='public'
                        AND tablename='administrative_audit_event'
                        AND policyname IN ('administrative_audit_read','administrative_audit_append'))
                      AND (SELECT count(*)=22 AND bool_and(c.relrowsecurity) FROM pg_class c
                        JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public'
                        AND c.relname IN ('demande','demande_date','facture','details_paiement',
                            'compte_paroisse','ecriture_comptable','demande_reversement','paroisse_abonnement',
                            'chorale','chorale_invitation','desktop_operation','desktop_tracking_reference',
                            'desktop_demand_change','desktop_sync_clock','horaire','type_demande','forfait_tarif',
                            'administrative_audit_event','type_demande_jour_autorise','forfait_tarif_jour_autorise',
                            'saspay_checkout','saspay_webhook_event'))
                      AND (SELECT count(*)=17 AND bool_and(t.tgenabled<>'D') FROM pg_trigger t
                        JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
                        WHERE n.nspname='public' AND t.tgname='business_mutation_audit')
                      AND (SELECT count(*)=2 AND bool_and(t.tgenabled<>'D') FROM pg_trigger t
                        JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
                        WHERE n.nspname='public' AND t.tgname IN ('users_security_stamp','parish_access_security_stamp'))
                      AND has_table_privilege(current_user,'public.administrative_audit_event','INSERT')
                    """, Boolean.class);
            return Boolean.TRUE.equals(intact) ? Health.up().build() : Health.down().build();
        } catch (RuntimeException unavailable) { return Health.down().build(); }
    }
}
