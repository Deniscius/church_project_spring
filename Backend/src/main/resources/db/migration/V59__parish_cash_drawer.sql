-- Caisse du secrétariat : chaque secrétaire compte et remet ses espèces, le comptable en accuse réception.

-- Dernier jour d'accès d'un stagiaire du secrétariat ; vide pour un compte sans limite.
ALTER TABLE users ADD COLUMN stage_fin date;

-- Personne du secrétariat qui a enregistré la demande ; vide quand le fidèle l'a faite lui-même.
ALTER TABLE demande ADD COLUMN enregistre_par_public_id uuid;
ALTER TABLE demande ADD COLUMN enregistre_par_nom varchar(255);

CREATE TABLE caisse_cloture (
    id bigserial PRIMARY KEY,
    public_id uuid NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    paroisse_id bigint NOT NULL REFERENCES paroisse(id),
    secretaire_public_id uuid NOT NULL,
    secretaire_nom varchar(255) NOT NULL,
    cloture_par_public_id uuid NOT NULL,
    cloture_par_nom varchar(255) NOT NULL,
    cloture_le timestamp NOT NULL,
    premier_encaissement timestamp NOT NULL,
    dernier_encaissement timestamp NOT NULL,
    nombre integer NOT NULL CHECK (nombre > 0),
    montant_attendu bigint NOT NULL CHECK (montant_attendu > 0),
    montant_compte bigint NOT NULL CHECK (montant_compte >= 0),
    motif_ecart varchar(250),
    statut varchar(12) NOT NULL DEFAULT 'REMISE' CHECK (statut IN ('REMISE', 'RECUE', 'RENVOYEE')),
    traite_par_public_id uuid,
    traite_par_nom varchar(255),
    traite_le timestamp,
    motif_renvoi varchar(250),
    CHECK (montant_compte = montant_attendu OR length(trim(motif_ecart)) > 0),
    CHECK (statut <> 'RENVOYEE' OR length(trim(motif_renvoi)) > 0),
    CHECK ((statut = 'REMISE') = (traite_par_public_id IS NULL)),
    CHECK ((statut = 'REMISE') = (traite_le IS NULL)),
    -- Celui qui remet l'argent n'est jamais celui qui le reçoit.
    CHECK (traite_par_public_id IS NULL OR traite_par_public_id <> cloture_par_public_id)
);
CREATE INDEX caisse_cloture_paroisse ON caisse_cloture (paroisse_id, cloture_le DESC, id DESC);

ALTER TABLE caisse_cloture ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON caisse_cloture
    USING (tenant_row_allowed(paroisse_id)) WITH CHECK (tenant_row_allowed(paroisse_id));

ALTER TABLE details_paiement ADD COLUMN caisse_cloture_id bigint REFERENCES caisse_cloture(id);
-- Les espèces reçues avant cette mise à jour ne sont à remettre à personne : elles restent hors de la caisse suivie.
ALTER TABLE details_paiement ADD COLUMN caisse_suivie boolean NOT NULL DEFAULT false;
ALTER TABLE details_paiement ALTER COLUMN caisse_suivie SET DEFAULT true;
CREATE INDEX details_paiement_caisse_ouverte ON details_paiement (encaisseur_user_public_id)
    WHERE caisse_cloture_id IS NULL AND caisse_suivie AND statut_paiement = 'PAYE' AND NOT status_del;
CREATE INDEX details_paiement_caisse_cloture ON details_paiement (caisse_cloture_id) WHERE caisse_cloture_id IS NOT NULL;

CREATE FUNCTION protect_caisse_cloture() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'Cash drawers must be retained'; END IF;
    IF OLD.statut <> 'REMISE' THEN RAISE EXCEPTION 'Processed cash drawers are immutable'; END IF;
    IF (to_jsonb(NEW) - ARRAY['statut', 'traite_par_public_id', 'traite_par_nom', 'traite_le', 'motif_renvoi'])
        <> (to_jsonb(OLD) - ARRAY['statut', 'traite_par_public_id', 'traite_par_nom', 'traite_le', 'motif_renvoi']) THEN
        RAISE EXCEPTION 'Counted cash drawers are immutable';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER protect_caisse_cloture BEFORE UPDATE OR DELETE ON caisse_cloture
    FOR EACH ROW EXECUTE FUNCTION protect_caisse_cloture();

-- Un encaissement compté dans une caisse ne change plus tant que cette caisse n'a pas été renvoyée.
CREATE FUNCTION protect_counted_cash() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.caisse_cloture_id IS NULL THEN RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END; END IF;
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'Counted cash must be retained'; END IF;
    IF NEW.caisse_cloture_id IS DISTINCT FROM OLD.caisse_cloture_id
        AND NOT (NEW.caisse_cloture_id IS NULL
            AND EXISTS (SELECT 1 FROM caisse_cloture WHERE id = OLD.caisse_cloture_id AND statut = 'RENVOYEE')) THEN
        RAISE EXCEPTION 'Counted cash cannot leave its drawer';
    END IF;
    IF (NEW.montant, NEW.statut_paiement, NEW.status_del, NEW.encaisseur_user_public_id)
        IS DISTINCT FROM (OLD.montant, OLD.statut_paiement, OLD.status_del, OLD.encaisseur_user_public_id) THEN
        RAISE EXCEPTION 'Counted cash is immutable';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER protect_counted_cash BEFORE UPDATE OR DELETE ON details_paiement
    FOR EACH ROW EXECUTE FUNCTION protect_counted_cash();

DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'missanye_runtime') THEN
        GRANT SELECT, INSERT, UPDATE ON caisse_cloture TO missanye_runtime;
        GRANT USAGE, SELECT ON SEQUENCE caisse_cloture_id_seq TO missanye_runtime;
    END IF;
END $$;
