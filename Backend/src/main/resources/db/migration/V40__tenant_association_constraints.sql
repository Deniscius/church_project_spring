-- Composite foreign keys make cross-parish associations impossible even outside Hibernate.
ALTER TABLE type_demande ADD CONSTRAINT uq_type_demande_id_parish UNIQUE (id, paroisse_id);
ALTER TABLE horaire ADD CONSTRAINT uq_horaire_id_parish UNIQUE (id, paroisse_id);
ALTER TABLE demande ADD CONSTRAINT uq_demande_id_parish UNIQUE (id, paroisse_id);

ALTER TABLE forfait_tarif ADD COLUMN paroisse_id bigint;
UPDATE forfait_tarif f SET paroisse_id=t.paroisse_id FROM type_demande t WHERE t.id=f.type_demande_id;
ALTER TABLE forfait_tarif ALTER COLUMN paroisse_id SET NOT NULL;
ALTER TABLE forfait_tarif ADD CONSTRAINT uq_forfait_id_parish UNIQUE (id, paroisse_id);
ALTER TABLE forfait_tarif ADD CONSTRAINT fk_forfait_type_parish
    FOREIGN KEY (type_demande_id, paroisse_id) REFERENCES type_demande(id, paroisse_id);
CREATE FUNCTION derive_forfait_parish() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    SELECT paroisse_id INTO NEW.paroisse_id FROM type_demande WHERE id=NEW.type_demande_id;
    RETURN NEW;
END $$;
CREATE TRIGGER forfait_derive_parish BEFORE INSERT OR UPDATE ON forfait_tarif
    FOR EACH ROW EXECUTE FUNCTION derive_forfait_parish();

ALTER TABLE demande ADD CONSTRAINT fk_demande_type_parish
    FOREIGN KEY (type_demande_id, paroisse_id) REFERENCES type_demande(id, paroisse_id);
ALTER TABLE demande ADD CONSTRAINT fk_demande_forfait_parish
    FOREIGN KEY (forfait_tarif_id, paroisse_id) REFERENCES forfait_tarif(id, paroisse_id);
ALTER TABLE demande ADD CONSTRAINT fk_demande_horaire_parish
    FOREIGN KEY (horaire_id, paroisse_id) REFERENCES horaire(id, paroisse_id);

ALTER TABLE demande_date ADD COLUMN paroisse_id bigint;
UPDATE demande_date dd SET paroisse_id=d.paroisse_id FROM demande d WHERE d.id=dd.demande_id;
ALTER TABLE demande_date ALTER COLUMN paroisse_id SET NOT NULL;
ALTER TABLE demande_date ADD CONSTRAINT fk_demande_date_parent_parish
    FOREIGN KEY (demande_id, paroisse_id) REFERENCES demande(id, paroisse_id);
ALTER TABLE demande_date ADD CONSTRAINT fk_demande_date_horaire_parish
    FOREIGN KEY (horaire_id, paroisse_id) REFERENCES horaire(id, paroisse_id);
CREATE FUNCTION derive_demande_date_parish() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    SELECT paroisse_id INTO NEW.paroisse_id FROM demande WHERE id=NEW.demande_id;
    RETURN NEW;
END $$;
CREATE TRIGGER demande_date_derive_parish BEFORE INSERT OR UPDATE ON demande_date
    FOR EACH ROW EXECUTE FUNCTION derive_demande_date_parish();
