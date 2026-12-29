-- Une paroisse peut relire ses propres lignes du journal, jamais celles d'une autre.
-- L'application choisit ensuite les rôles et les actions visibles.
CREATE POLICY administrative_audit_parish_read ON administrative_audit_event FOR SELECT
    USING (paroisse_public_id = (SELECT p.public_id FROM paroisse p
        WHERE p.id = nullif(current_setting('app.tenant_id', true), '')::bigint));
