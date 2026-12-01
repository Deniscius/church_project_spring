-- Runtime role must be non-owner and NOBYPASSRLS (see scripts/configure_runtime_role.sql).
-- Migration owners intentionally retain access for seed/migration operations.
CREATE FUNCTION tenant_row_allowed(parish bigint) RETURNS boolean
LANGUAGE sql STABLE PARALLEL SAFE AS $$
    SELECT coalesce(current_setting('app.platform_access',true),'')='true'
        OR parish = nullif(current_setting('app.tenant_id',true),'')::bigint
$$;

ALTER TABLE demande ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON demande USING (tenant_row_allowed(paroisse_id)) WITH CHECK (tenant_row_allowed(paroisse_id));

ALTER TABLE demande_date ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON demande_date USING (tenant_row_allowed(paroisse_id)) WITH CHECK (tenant_row_allowed(paroisse_id));

ALTER TABLE facture ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON facture USING (EXISTS (SELECT 1 FROM demande d WHERE d.id=demande_id AND tenant_row_allowed(d.paroisse_id))) WITH CHECK (EXISTS (SELECT 1 FROM demande d WHERE d.id=demande_id AND tenant_row_allowed(d.paroisse_id)));

ALTER TABLE details_paiement ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON details_paiement USING (EXISTS (SELECT 1 FROM facture f JOIN demande d ON d.id=f.demande_id WHERE f.id=facture_id AND tenant_row_allowed(d.paroisse_id))) WITH CHECK (EXISTS (SELECT 1 FROM facture f JOIN demande d ON d.id=f.demande_id WHERE f.id=facture_id AND tenant_row_allowed(d.paroisse_id)));

ALTER TABLE compte_paroisse ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON compte_paroisse USING (tenant_row_allowed(paroisse_id)) WITH CHECK (tenant_row_allowed(paroisse_id));

ALTER TABLE ecriture_comptable ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON ecriture_comptable USING (tenant_row_allowed(paroisse_id)) WITH CHECK (tenant_row_allowed(paroisse_id));

ALTER TABLE demande_reversement ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON demande_reversement USING (tenant_row_allowed(paroisse_id)) WITH CHECK (tenant_row_allowed(paroisse_id));

ALTER TABLE paroisse_abonnement ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON paroisse_abonnement USING (tenant_row_allowed(paroisse_id)) WITH CHECK (tenant_row_allowed(paroisse_id));

ALTER TABLE chorale ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON chorale USING (tenant_row_allowed(paroisse_id)) WITH CHECK (tenant_row_allowed(paroisse_id));

ALTER TABLE chorale_invitation ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON chorale_invitation USING (EXISTS (SELECT 1 FROM chorale c WHERE c.id=chorale_id AND tenant_row_allowed(c.paroisse_id))) WITH CHECK (EXISTS (SELECT 1 FROM chorale c WHERE c.id=chorale_id AND tenant_row_allowed(c.paroisse_id)));

ALTER TABLE desktop_operation ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON desktop_operation USING (EXISTS (SELECT 1 FROM paroisse p WHERE p.public_id=parish_id AND tenant_row_allowed(p.id))) WITH CHECK (EXISTS (SELECT 1 FROM paroisse p WHERE p.public_id=parish_id AND tenant_row_allowed(p.id)));

ALTER TABLE desktop_tracking_reference ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON desktop_tracking_reference
    USING (EXISTS (SELECT 1 FROM demande d WHERE d.public_id=demande_public_id AND tenant_row_allowed(d.paroisse_id)))
    WITH CHECK (EXISTS (SELECT 1 FROM demande d WHERE d.public_id=demande_public_id AND tenant_row_allowed(d.paroisse_id)));

ALTER TABLE desktop_demand_change ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON desktop_demand_change USING (tenant_row_allowed(parish_id)) WITH CHECK (tenant_row_allowed(parish_id));

ALTER TABLE desktop_sync_clock ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON desktop_sync_clock USING (tenant_row_allowed(parish_id)) WITH CHECK (tenant_row_allowed(parish_id));

ALTER TABLE horaire ENABLE ROW LEVEL SECURITY;
CREATE POLICY catalogue_public_read ON horaire FOR SELECT USING (true);
CREATE POLICY catalogue_insert ON horaire FOR INSERT WITH CHECK (tenant_row_allowed(paroisse_id));
CREATE POLICY catalogue_update ON horaire FOR UPDATE USING (tenant_row_allowed(paroisse_id)) WITH CHECK (tenant_row_allowed(paroisse_id));
CREATE POLICY catalogue_delete ON horaire FOR DELETE USING (tenant_row_allowed(paroisse_id));

ALTER TABLE type_demande ENABLE ROW LEVEL SECURITY;
CREATE POLICY catalogue_public_read ON type_demande FOR SELECT USING (true);
CREATE POLICY catalogue_insert ON type_demande FOR INSERT WITH CHECK (tenant_row_allowed(paroisse_id));
CREATE POLICY catalogue_update ON type_demande FOR UPDATE USING (tenant_row_allowed(paroisse_id)) WITH CHECK (tenant_row_allowed(paroisse_id));
CREATE POLICY catalogue_delete ON type_demande FOR DELETE USING (tenant_row_allowed(paroisse_id));

ALTER TABLE forfait_tarif ENABLE ROW LEVEL SECURITY;
CREATE POLICY catalogue_public_read ON forfait_tarif FOR SELECT USING (true);
CREATE POLICY catalogue_insert ON forfait_tarif FOR INSERT WITH CHECK (tenant_row_allowed(paroisse_id));
CREATE POLICY catalogue_update ON forfait_tarif FOR UPDATE USING (tenant_row_allowed(paroisse_id)) WITH CHECK (tenant_row_allowed(paroisse_id));
CREATE POLICY catalogue_delete ON forfait_tarif FOR DELETE USING (tenant_row_allowed(paroisse_id));

ALTER TABLE administrative_audit_event ENABLE ROW LEVEL SECURITY;
CREATE POLICY administrative_audit_read ON administrative_audit_event FOR SELECT
    USING (coalesce(current_setting('app.platform_access',true),'')='true'
        OR actor_public_id=nullif(current_setting('app.actor_id',true),'')::uuid);
CREATE POLICY administrative_audit_append ON administrative_audit_event FOR INSERT WITH CHECK (true);

ALTER TABLE type_demande_jour_autorise ENABLE ROW LEVEL SECURITY;
CREATE POLICY catalogue_public_read ON type_demande_jour_autorise FOR SELECT USING (true);
CREATE POLICY catalogue_insert ON type_demande_jour_autorise FOR INSERT WITH CHECK (EXISTS (SELECT 1 FROM type_demande p WHERE p.id=type_demande_id AND tenant_row_allowed(p.paroisse_id)));
CREATE POLICY catalogue_update ON type_demande_jour_autorise FOR UPDATE USING (EXISTS (SELECT 1 FROM type_demande p WHERE p.id=type_demande_id AND tenant_row_allowed(p.paroisse_id))) WITH CHECK (EXISTS (SELECT 1 FROM type_demande p WHERE p.id=type_demande_id AND tenant_row_allowed(p.paroisse_id)));
CREATE POLICY catalogue_delete ON type_demande_jour_autorise FOR DELETE USING (EXISTS (SELECT 1 FROM type_demande p WHERE p.id=type_demande_id AND tenant_row_allowed(p.paroisse_id)));

ALTER TABLE forfait_tarif_jour_autorise ENABLE ROW LEVEL SECURITY;
CREATE POLICY catalogue_public_read ON forfait_tarif_jour_autorise FOR SELECT USING (true);
CREATE POLICY catalogue_insert ON forfait_tarif_jour_autorise FOR INSERT WITH CHECK (EXISTS (SELECT 1 FROM forfait_tarif p WHERE p.id=forfait_tarif_id AND tenant_row_allowed(p.paroisse_id)));
CREATE POLICY catalogue_update ON forfait_tarif_jour_autorise FOR UPDATE USING (EXISTS (SELECT 1 FROM forfait_tarif p WHERE p.id=forfait_tarif_id AND tenant_row_allowed(p.paroisse_id))) WITH CHECK (EXISTS (SELECT 1 FROM forfait_tarif p WHERE p.id=forfait_tarif_id AND tenant_row_allowed(p.paroisse_id)));
CREATE POLICY catalogue_delete ON forfait_tarif_jour_autorise FOR DELETE USING (EXISTS (SELECT 1 FROM forfait_tarif p WHERE p.id=forfait_tarif_id AND tenant_row_allowed(p.paroisse_id)));

ALTER TABLE saspay_checkout ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON saspay_checkout USING (
    coalesce(current_setting('app.platform_access',true),'')='true'
    OR (purpose='DEMANDE' AND EXISTS (SELECT 1 FROM facture f JOIN demande d ON d.id=f.demande_id WHERE f.public_id=target_id AND tenant_row_allowed(d.paroisse_id)))
    OR (purpose='ABONNEMENT' AND EXISTS (SELECT 1 FROM paroisse_abonnement a WHERE a.public_id=target_id AND tenant_row_allowed(a.paroisse_id)))
);
ALTER TABLE saspay_webhook_event ENABLE ROW LEVEL SECURITY;
CREATE POLICY platform_only ON saspay_webhook_event
    USING (coalesce(current_setting('app.platform_access',true),'')='true');
