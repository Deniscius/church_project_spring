ALTER TABLE horaire ADD CONSTRAINT uq_liturgy_horaire_public_parish UNIQUE(public_id,paroisse_id);
ALTER TABLE liturgy_event ADD COLUMN source_horaire_id uuid;
ALTER TABLE liturgy_event ADD COLUMN source_date date;
ALTER TABLE liturgy_event ADD COLUMN source_origin_id uuid;
ALTER TABLE liturgy_event ADD CONSTRAINT liturgy_origin_tenant FOREIGN KEY(source_origin_id,paroisse_id) REFERENCES horaire(public_id,paroisse_id);
ALTER TABLE liturgy_event ADD COLUMN source_specific boolean NOT NULL DEFAULT false;
ALTER TABLE liturgy_event ADD COLUMN source_state varchar(12) NOT NULL DEFAULT 'MANUAL' CHECK(source_state IN ('MANUAL','SYNCED','REVIEW','REMOVED'));
ALTER TABLE liturgy_event ADD CONSTRAINT liturgy_source_tenant FOREIGN KEY(source_horaire_id,paroisse_id) REFERENCES horaire(public_id,paroisse_id);
ALTER TABLE liturgy_event ADD CONSTRAINT liturgy_source_complete CHECK((source_horaire_id IS NULL AND source_date IS NULL AND source_state='MANUAL') OR (source_horaire_id IS NOT NULL AND source_date IS NOT NULL AND source_state<>'MANUAL' AND kind='MASS'));
CREATE UNIQUE INDEX liturgy_source_occurrence ON liturgy_event(paroisse_id,source_horaire_id,source_date) WHERE source_horaire_id IS NOT NULL;
CREATE INDEX liturgy_source_calendar ON liturgy_event(paroisse_id,source_date) WHERE source_horaire_id IS NOT NULL;
ALTER TABLE liturgy_participant ADD COLUMN version bigint NOT NULL DEFAULT 0;
CREATE TABLE liturgy_participant_service (
 participant_id uuid NOT NULL, paroisse_id bigint NOT NULL, role_code varchar(40) NOT NULL,
 PRIMARY KEY(participant_id,role_code),
 FOREIGN KEY(participant_id,paroisse_id) REFERENCES liturgy_participant(public_id,paroisse_id),
 FOREIGN KEY(paroisse_id,role_code) REFERENCES liturgy_role(paroisse_id,code)
);
ALTER TABLE liturgy_participant_service ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON liturgy_participant_service USING(tenant_row_allowed(paroisse_id)) WITH CHECK(tenant_row_allowed(paroisse_id));
-- Preserve already-used services, and give existing people sensible editable defaults.
INSERT INTO liturgy_role(paroisse_id,code,label)
SELECT DISTINCT p.paroisse_id,r.code,r.label FROM liturgy_participant p CROSS JOIN (VALUES
 ('CELEBRANT','Célébrant principal'),('CONCELEBRANT','Concélébrant'),('FIRST_READING','Première lecture'),('PSALM','Psaume'),('SECOND_READING','Deuxième lecture'),('CHOIR','Chorale'),('ASSOCIATION','Association'),('FIDEI_CUSTOS','Fidei custos'),('SERVERS','Servants d’autel')) r(code,label) ON CONFLICT DO NOTHING;
INSERT INTO liturgy_participant_service(participant_id,paroisse_id,role_code)
SELECT p.public_id,p.paroisse_id,r.code FROM liturgy_participant p JOIN liturgy_role r ON r.paroisse_id=p.paroisse_id
WHERE (p.kind='PRIEST' AND r.code IN ('CELEBRANT','CONCELEBRANT')) OR (p.kind='PERSON' AND r.code IN ('FIRST_READING','PSALM','SECOND_READING')) OR (p.kind='GROUP' AND r.code IN ('CHOIR','ASSOCIATION','FIDEI_CUSTOS','SERVERS'));
INSERT INTO liturgy_participant_service SELECT DISTINCT participant_id,paroisse_id,role_code FROM liturgy_assignment ON CONFLICT DO NOTHING;
CREATE TRIGGER participant_service_audit AFTER INSERT OR DELETE ON liturgy_participant_service FOR EACH ROW EXECUTE FUNCTION audit_liturgy_mutation();
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='missanye_runtime') THEN
  GRANT SELECT,INSERT,DELETE ON liturgy_participant_service TO missanye_runtime;
 END IF;
END $$;
