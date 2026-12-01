-- Parish-owned planning; separate from paid intention schedules and accounting.
CREATE TABLE liturgy_participant (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL REFERENCES paroisse(id),
 name varchar(150) NOT NULL, kind varchar(12) NOT NULL CHECK(kind IN ('PRIEST','PERSON','GROUP')),
 choir_id bigint REFERENCES chorale(id), active boolean NOT NULL DEFAULT true,
 UNIQUE(public_id,paroisse_id), UNIQUE(choir_id), CHECK(choir_id IS NULL OR kind='GROUP')
);
CREATE TABLE liturgy_role (
 paroisse_id bigint NOT NULL REFERENCES paroisse(id), code varchar(40) NOT NULL,
 label varchar(100) NOT NULL, PRIMARY KEY(paroisse_id,code)
);
CREATE TABLE liturgy_event (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL REFERENCES paroisse(id),
 title varchar(150) NOT NULL, kind varchar(15) NOT NULL CHECK(kind IN ('MASS','ADORATION','CONFESSION','MEETING','PASSION','OTHER')),
 starts_at timestamp NOT NULL, ends_at timestamp NOT NULL, place varchar(150) NOT NULL,
 status varchar(12) NOT NULL DEFAULT 'DRAFT' CHECK(status IN ('DRAFT','PUBLISHED','CANCELLED')),
 version bigint NOT NULL DEFAULT 0, UNIQUE(public_id,paroisse_id), CHECK(ends_at>starts_at)
);
CREATE INDEX liturgy_event_period ON liturgy_event(paroisse_id,starts_at);
CREATE TABLE liturgy_assignment (
 event_id uuid NOT NULL, paroisse_id bigint NOT NULL, participant_id uuid NOT NULL,
 role_code varchar(40) NOT NULL,
 PRIMARY KEY(event_id,participant_id,role_code),
 FOREIGN KEY(event_id,paroisse_id) REFERENCES liturgy_event(public_id,paroisse_id),
 FOREIGN KEY(participant_id,paroisse_id) REFERENCES liturgy_participant(public_id,paroisse_id),
 FOREIGN KEY(paroisse_id,role_code) REFERENCES liturgy_role(paroisse_id,code)
);
CREATE INDEX liturgy_assignment_participant ON liturgy_assignment(paroisse_id,participant_id);
CREATE TABLE liturgy_absence (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL,
 participant_id uuid NOT NULL, starts_at timestamp NOT NULL, ends_at timestamp NOT NULL,
 FOREIGN KEY(participant_id,paroisse_id) REFERENCES liturgy_participant(public_id,paroisse_id), CHECK(ends_at>starts_at)
);
CREATE INDEX liturgy_absence_period ON liturgy_absence(paroisse_id,participant_id,starts_at);
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['liturgy_participant','liturgy_role','liturgy_event','liturgy_assignment','liturgy_absence'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY tenant_isolation ON %I USING (tenant_row_allowed(paroisse_id)) WITH CHECK (tenant_row_allowed(paroisse_id))',t);
 END LOOP;
END $$;
-- Composite foreign key protects both participant writes and later choir updates.
ALTER TABLE chorale ADD CONSTRAINT uq_liturgy_choir_parish UNIQUE(id,paroisse_id);
ALTER TABLE liturgy_participant ADD CONSTRAINT liturgy_choir_same_parish
 FOREIGN KEY(choir_id,paroisse_id) REFERENCES chorale(id,paroisse_id);
-- Complete replacement history; application audit summaries are deliberately length-limited.
CREATE TABLE liturgy_revision (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL, event_id uuid NOT NULL,
 event_version bigint NOT NULL, UNIQUE(event_id,event_version), before_assignments jsonb NOT NULL, after_assignments jsonb NOT NULL,
 reason varchar(250) NOT NULL, actor_id uuid, created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(event_id,paroisse_id) REFERENCES liturgy_event(public_id,paroisse_id)
);
CREATE INDEX liturgy_revision_event ON liturgy_revision(paroisse_id,event_id,event_version DESC);
ALTER TABLE liturgy_revision ENABLE ROW LEVEL SECURITY;
CREATE POLICY liturgy_revision_read ON liturgy_revision FOR SELECT USING(tenant_row_allowed(paroisse_id));
CREATE POLICY liturgy_revision_append ON liturgy_revision FOR INSERT WITH CHECK(tenant_row_allowed(paroisse_id));
CREATE FUNCTION protect_liturgy_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Liturgical revisions are immutable'; END $$;
CREATE TRIGGER immutable_liturgy_revision BEFORE UPDATE OR DELETE ON liturgy_revision FOR EACH ROW EXECUTE FUNCTION protect_liturgy_revision();
-- The established production runtime identity has no default grants on future tables.
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='missanye_runtime') THEN
  GRANT SELECT,INSERT,UPDATE,DELETE ON liturgy_participant,liturgy_role,liturgy_event,liturgy_assignment,liturgy_absence TO missanye_runtime;
  GRANT SELECT,INSERT ON liturgy_revision TO missanye_runtime;
 END IF;
END $$;
-- Direct SQL mutations also leave a trace without copying names, contacts or free text.
CREATE FUNCTION audit_liturgy_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE previous jsonb='{}'; following jsonb='{}'; row_data jsonb; before_safe jsonb; after_safe jsonb;
 parish_uuid uuid; target uuid;
 fields text[]=ARRAY['public_id','paroisse_id','kind','active','choir_id','starts_at','ends_at','status','version','event_id','participant_id','role_code','code'];
BEGIN
 IF TG_OP<>'INSERT' THEN previous=to_jsonb(OLD); END IF;
 IF TG_OP<>'DELETE' THEN following=to_jsonb(NEW); END IF;
 row_data=CASE WHEN TG_OP='DELETE' THEN previous ELSE following END;
 SELECT coalesce(jsonb_object_agg(key,value),'{}') INTO before_safe FROM jsonb_each(previous) WHERE key=ANY(fields);
 SELECT coalesce(jsonb_object_agg(key,value),'{}') INTO after_safe FROM jsonb_each(following) WHERE key=ANY(fields);
 SELECT public_id INTO parish_uuid FROM paroisse WHERE id=(row_data->>'paroisse_id')::bigint;
 target=coalesce(nullif(row_data->>'public_id','')::uuid,nullif(row_data->>'event_id','')::uuid,parish_uuid);
 INSERT INTO administrative_audit_event(public_id,action,target_type,target_public_id,paroisse_public_id,actor_public_id,actor_username,actor_name,details,request_id,outcome,changes)
 VALUES(gen_random_uuid(),'DB_'||TG_OP||'_'||upper(TG_TABLE_NAME),'LITURGY',target,parish_uuid,
 nullif(current_setting('app.actor_id',true),'')::uuid,'SYSTEM','Opération liturgique','source=DATABASE',nullif(current_setting('app.request_id',true),'')::uuid,'SUCCESS',jsonb_build_object('before',before_safe,'after',after_safe));
 RETURN NULL;
END $$;
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['liturgy_participant','liturgy_role','liturgy_event','liturgy_assignment','liturgy_absence'] LOOP
  EXECUTE format('CREATE TRIGGER liturgy_mutation_audit AFTER INSERT OR UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION audit_liturgy_mutation()',t);
 END LOOP;
END $$;
