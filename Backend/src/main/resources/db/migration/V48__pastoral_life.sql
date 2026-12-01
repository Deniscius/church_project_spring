-- Parish directory reuses liturgical identities; responsibilities do not grant RBAC rights.
CREATE TABLE pastoral_structure (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL REFERENCES paroisse(id),
 name varchar(150) NOT NULL, kind varchar(20) NOT NULL CHECK(kind IN ('CPP','CPAE','COMMISSION','ASSOCIATION','CHOIR','MOVEMENT','FEDERATION','OTHER')),
 choir_id bigint, active boolean NOT NULL DEFAULT true, version bigint NOT NULL DEFAULT 1,
 UNIQUE(public_id,paroisse_id), UNIQUE(choir_id),
 FOREIGN KEY(choir_id,paroisse_id) REFERENCES chorale(id,paroisse_id),
 CHECK((choir_id IS NULL) OR kind='CHOIR')
);
CREATE INDEX pastoral_structure_parish ON pastoral_structure(paroisse_id,name);
CREATE TABLE pastoral_contact (
 participant_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL, email varchar(200), phone varchar(40),
 FOREIGN KEY(participant_id,paroisse_id) REFERENCES liturgy_participant(public_id,paroisse_id)
);
CREATE TABLE pastoral_mandate (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL, participant_id uuid NOT NULL, structure_id uuid NOT NULL,
 responsibility varchar(150) NOT NULL, starts_on date NOT NULL, ends_on date, version bigint NOT NULL DEFAULT 1,
 FOREIGN KEY(participant_id,paroisse_id) REFERENCES liturgy_participant(public_id,paroisse_id),
 FOREIGN KEY(structure_id,paroisse_id) REFERENCES pastoral_structure(public_id,paroisse_id),
 CHECK(ends_on IS NULL OR ends_on>=starts_on)
);
CREATE INDEX pastoral_mandate_period ON pastoral_mandate(paroisse_id,structure_id,starts_on);
CREATE INDEX pastoral_mandate_person ON pastoral_mandate(paroisse_id,participant_id);
CREATE TABLE pastoral_year (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL REFERENCES paroisse(id), name varchar(150) NOT NULL,
 starts_on date NOT NULL, ends_on date NOT NULL, zone varchar(60) NOT NULL, version bigint NOT NULL DEFAULT 1,
 UNIQUE(public_id,paroisse_id), CHECK(ends_on>=starts_on AND ends_on<=starts_on+INTERVAL '2 years')
);
CREATE INDEX pastoral_year_period ON pastoral_year(paroisse_id,starts_on);
CREATE TABLE pastoral_activity (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL, year_id uuid NOT NULL, structure_id uuid,
 title varchar(150) NOT NULL, starts_on date, ends_on date, at_time time,
 duration_minutes integer NOT NULL CHECK(duration_minutes BETWEEN 1 AND 10080),
 frequency varchar(20) NOT NULL CHECK(frequency IN ('ONCE','WEEKLY','MONTHLY_DATE','FIRST_WEEKDAY','LAST_WEEKDAY')),
 weekday varchar(10), after_celebration_id uuid, place varchar(150) NOT NULL,
 status varchar(20) NOT NULL CHECK(status IN ('DRAFT','CONFIRMED','CANCELLED')), version bigint NOT NULL DEFAULT 1,
 FOREIGN KEY(year_id,paroisse_id) REFERENCES pastoral_year(public_id,paroisse_id),
 FOREIGN KEY(structure_id,paroisse_id) REFERENCES pastoral_structure(public_id,paroisse_id),
 FOREIGN KEY(after_celebration_id,paroisse_id) REFERENCES liturgy_event(public_id,paroisse_id),
 CHECK(ends_on IS NULL OR ends_on>=starts_on),
 CHECK(starts_on IS NOT NULL OR (ends_on IS NULL AND at_time IS NULL AND frequency='ONCE' AND after_celebration_id IS NULL AND status<>'CONFIRMED'))
);
CREATE INDEX pastoral_activity_calendar ON pastoral_activity(paroisse_id,starts_on,ends_on);
CREATE INDEX pastoral_activity_year ON pastoral_activity(paroisse_id,year_id);
-- Retries after connection loss return the same result only for the same actor and payload.
CREATE TABLE pastoral_operation (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL REFERENCES paroisse(id), actor_id uuid NOT NULL,
 request_hash varchar(64) NOT NULL, entity_id uuid NOT NULL, entity_version bigint NOT NULL, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX pastoral_operation_parish ON pastoral_operation(paroisse_id,created_at);
CREATE FUNCTION protect_pastoral_operation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Pastoral operation receipts are immutable'; END $$;
CREATE TRIGGER pastoral_operation_immutable BEFORE UPDATE OR DELETE ON pastoral_operation FOR EACH ROW EXECUTE FUNCTION protect_pastoral_operation();
CREATE FUNCTION audit_pastoral_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE data jsonb; parish_uuid uuid; target uuid;
BEGIN
 data=CASE WHEN TG_OP='DELETE' THEN to_jsonb(OLD) ELSE to_jsonb(NEW) END;
 SELECT public_id INTO parish_uuid FROM paroisse WHERE id=(data->>'paroisse_id')::bigint;
 target=coalesce((data->>'public_id')::uuid,(data->>'participant_id')::uuid);
 INSERT INTO administrative_audit_event(public_id,action,target_type,target_public_id,paroisse_public_id,actor_public_id,actor_username,actor_name,details,request_id,outcome,changes)
 VALUES(gen_random_uuid(),'DB_'||TG_OP||'_'||upper(TG_TABLE_NAME),'PASTORAL',target,parish_uuid,
 nullif(current_setting('app.actor_id',true),'')::uuid,'SYSTEM','Opération pastorale','source=DATABASE',nullif(current_setting('app.request_id',true),'')::uuid,'SUCCESS',
 jsonb_build_object('operation',TG_OP,'version',data->'version'));
 RETURN NULL;
END $$;
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['pastoral_structure','pastoral_contact','pastoral_mandate','pastoral_year','pastoral_activity','pastoral_operation'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY tenant_isolation ON %I USING(tenant_row_allowed(paroisse_id)) WITH CHECK(tenant_row_allowed(paroisse_id))',t);
  IF t<>'pastoral_operation' THEN
   EXECUTE format('CREATE TRIGGER pastoral_mutation_audit AFTER INSERT OR UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION audit_pastoral_mutation()',t);
  END IF;
 END LOOP;
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='missanye_runtime') THEN
  GRANT SELECT,INSERT,UPDATE ON pastoral_structure,pastoral_contact,pastoral_mandate,pastoral_year,pastoral_activity TO missanye_runtime;
  GRANT SELECT,INSERT ON pastoral_operation TO missanye_runtime;
 END IF;
END $$;
-- Reuse the existing O(1) desktop change clock; no second polling counter.
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['pastoral_structure','pastoral_contact','pastoral_mandate','pastoral_year','pastoral_activity','liturgy_participant','liturgy_participant_service','liturgy_event','liturgy_assignment','liturgy_absence','parish_collection','parish_collection_line','parish_collection_closure','parish_collection_category'] LOOP
  EXECUTE format('CREATE TRIGGER desktop_domain_change AFTER INSERT OR UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION desktop_track_catalogue_change(''direct'',''other'')',t);
 END LOOP;
END $$;
