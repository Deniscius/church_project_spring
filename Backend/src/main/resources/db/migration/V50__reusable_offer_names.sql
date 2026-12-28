-- Un tarif ou une demande supprimés ne doivent plus empêcher d'en recréer un du même nom.
ALTER TABLE forfait_tarif DROP CONSTRAINT IF EXISTS uk_forfait_tarif_nom_type_demande;
CREATE UNIQUE INDEX uk_forfait_tarif_nom_type_active
    ON forfait_tarif (type_demande_id, nom_forfait)
    WHERE status_del = false;

ALTER TABLE forfait_tarif DROP CONSTRAINT IF EXISTS forfait_tarif_code_forfait_key;
CREATE UNIQUE INDEX uk_forfait_tarif_code_active
    ON forfait_tarif (code_forfait)
    WHERE status_del = false;

ALTER TABLE type_demande DROP CONSTRAINT IF EXISTS uk_type_demande_libelle_paroisse_type;
CREATE UNIQUE INDEX uk_type_demande_libelle_paroisse_active
    ON type_demande (paroisse_id, libelle, type_principal)
    WHERE status_del = false;
