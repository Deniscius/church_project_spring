-- Un groupe de prière n'est ni un mouvement ni une association.
ALTER TABLE pastoral_structure DROP CONSTRAINT pastoral_structure_kind_check;
ALTER TABLE pastoral_structure ADD CONSTRAINT pastoral_structure_kind_check
    CHECK(kind IN ('CPP','CPAE','COMMISSION','ASSOCIATION','CHOIR','MOVEMENT','PRAYER_GROUP','FEDERATION','OTHER'));

-- Date limite de remise des programmes, la même pour tous les groupes de l'année.
ALTER TABLE pastoral_year ADD COLUMN programs_due_on date;

-- Beaucoup de groupes se réunissent le deuxième ou le troisième samedi du mois.
ALTER TABLE pastoral_activity DROP CONSTRAINT pastoral_activity_frequency_check;
ALTER TABLE pastoral_activity ADD CONSTRAINT pastoral_activity_frequency_check
    CHECK(frequency IN ('ONCE','WEEKLY','MONTHLY_DATE','FIRST_WEEKDAY','SECOND_WEEKDAY','THIRD_WEEKDAY','LAST_WEEKDAY'));
-- Mot du curé ou du vicaire quand il renvoie une activité au groupe.
ALTER TABLE pastoral_activity ADD COLUMN review_note varchar(300);
ALTER TABLE pastoral_activity ADD CONSTRAINT pastoral_activity_tenant UNIQUE(public_id,paroisse_id);

-- Le programme annuel d'un groupe. Ses lignes sont les activités du groupe pour l'année ; sans groupe, celles de toute la paroisse.
CREATE TABLE pastoral_program (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL, year_id uuid NOT NULL, structure_id uuid,
 status varchar(12) NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','SUBMITTED','VALIDATED')),
 submitted_at timestamptz, submitted_by varchar(200), validated_at timestamptz, validated_by varchar(200),
 -- Lien du responsable : 0 tant qu'aucun n'a été donné ; en donner un autre ferme le précédent.
 link_number integer NOT NULL DEFAULT 0,
 version bigint NOT NULL DEFAULT 0,
 FOREIGN KEY(year_id,paroisse_id) REFERENCES pastoral_year(public_id,paroisse_id),
 FOREIGN KEY(structure_id,paroisse_id) REFERENCES pastoral_structure(public_id,paroisse_id)
);
CREATE UNIQUE INDEX pastoral_program_group ON pastoral_program(paroisse_id,year_id,coalesce(structure_id,'00000000-0000-0000-0000-000000000000'::uuid));

-- Ce qui s'est vraiment passé. Une rencontre habituelle sans note compte comme tenue.
CREATE TABLE pastoral_occurrence_note (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL, activity_id uuid NOT NULL, on_date date NOT NULL,
 outcome varchar(10) NOT NULL CHECK(outcome IN ('HELD','MOVED','CANCELLED')),
 moved_to date, moved_time time, noted_at timestamptz NOT NULL DEFAULT now(), noted_by varchar(200),
 UNIQUE(activity_id,on_date), CHECK(outcome='MOVED' OR (moved_to IS NULL AND moved_time IS NULL)),
 FOREIGN KEY(activity_id,paroisse_id) REFERENCES pastoral_activity(public_id,paroisse_id) ON DELETE CASCADE
);
CREATE INDEX pastoral_occurrence_note_period ON pastoral_occurrence_note(paroisse_id,on_date);

DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['pastoral_program','pastoral_occurrence_note'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY tenant_isolation ON %I USING(tenant_row_allowed(paroisse_id)) WITH CHECK(tenant_row_allowed(paroisse_id))',t);
  EXECUTE format('CREATE TRIGGER pastoral_mutation_audit AFTER INSERT OR UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION audit_pastoral_mutation()',t);
  EXECUTE format('CREATE TRIGGER desktop_domain_change AFTER INSERT OR UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION desktop_track_catalogue_change(''direct'',''other'')',t);
 END LOOP;
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='missanye_runtime') THEN
  GRANT SELECT,INSERT,UPDATE,DELETE ON pastoral_occurrence_note TO missanye_runtime;
  GRANT SELECT,INSERT,UPDATE ON pastoral_program TO missanye_runtime;
  -- Un brouillon retiré par son groupe ne laisse rien ; une activité validée est annulée, jamais effacée.
  GRANT DELETE ON pastoral_activity TO missanye_runtime;
 END IF;
END $$;
