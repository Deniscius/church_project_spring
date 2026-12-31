-- La plateforme ouvre le suivi des équipes et le clergé paroisse par paroisse ; fermé, le planning reste celui d'avant.
ALTER TABLE paroisse ADD COLUMN liturgy_follow_up boolean NOT NULL DEFAULT false;

-- Suivi des équipes liturgiques : réponse de chacun, déroulement réel, groupes réunis et services attendus.
ALTER TABLE liturgy_assignment ADD COLUMN answer varchar(12) NOT NULL DEFAULT 'PENDING' CHECK(answer IN ('PENDING','CONFIRMED','UNAVAILABLE'));
ALTER TABLE liturgy_assignment ADD COLUMN answered_at timestamptz;
ALTER TABLE liturgy_assignment ADD COLUMN answered_by varchar(150);
-- NULL tant que le déroulement de la messe n'a pas été noté.
ALTER TABLE liturgy_assignment ADD COLUMN served boolean;
ALTER TABLE liturgy_assignment ADD COLUMN replaces uuid;
ALTER TABLE liturgy_assignment ADD CONSTRAINT liturgy_replaced_tenant FOREIGN KEY(replaces,paroisse_id) REFERENCES liturgy_participant(public_id,paroisse_id);

ALTER TABLE liturgy_event ADD COLUMN psalm_sung boolean NOT NULL DEFAULT true;
ALTER TABLE liturgy_event ADD COLUMN attendance_at timestamptz;

-- Chaque paroisse dit quels services elle attend, et quand.
ALTER TABLE liturgy_role ADD COLUMN need varchar(10) NOT NULL DEFAULT 'OPTIONAL' CHECK(need IN ('ALWAYS','SUNDAY','OPTIONAL','HIDDEN'));
UPDATE liturgy_role SET need='ALWAYS' WHERE code='CELEBRANT';
UPDATE liturgy_role SET need='SUNDAY' WHERE code IN ('FIRST_READING','PSALM','SECOND_READING','CHOIR','SERVERS','FIDEI_CUSTOS');

-- Une fédération de chorales, par exemple : la choisir revient à choisir ses membres, et chacun répond pour lui-même.
CREATE TABLE liturgy_group_member (
 group_id uuid NOT NULL, member_id uuid NOT NULL, paroisse_id bigint NOT NULL,
 PRIMARY KEY(group_id,member_id), CHECK(group_id<>member_id),
 FOREIGN KEY(group_id,paroisse_id) REFERENCES liturgy_participant(public_id,paroisse_id),
 FOREIGN KEY(member_id,paroisse_id) REFERENCES liturgy_participant(public_id,paroisse_id)
);
CREATE INDEX liturgy_group_member_parish ON liturgy_group_member(paroisse_id,member_id);
ALTER TABLE liturgy_group_member ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON liturgy_group_member USING(tenant_row_allowed(paroisse_id)) WITH CHECK(tenant_row_allowed(paroisse_id));

-- Le curé et ses collaborateurs directs, présents et anciens. Une personne peut y figurer sans compte.
CREATE TABLE clergy_member (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL REFERENCES paroisse(id),
 name varchar(150) NOT NULL CHECK(length(trim(name))>0),
 duty varchar(12) NOT NULL CHECK(duty IN ('CURE','VICAIRE','PRETRE','DIACRE','SEMINARISTE')),
 started_on date, ended_on date, CHECK(ended_on>=started_on),
 participant_id uuid, user_public_id uuid,
 version bigint NOT NULL DEFAULT 0,
 FOREIGN KEY(participant_id,paroisse_id) REFERENCES liturgy_participant(public_id,paroisse_id)
);
CREATE INDEX clergy_member_parish ON clergy_member(paroisse_id,ended_on);
CREATE INDEX clergy_member_participant ON clergy_member(participant_id) WHERE participant_id IS NOT NULL;
ALTER TABLE clergy_member ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON clergy_member USING(tenant_row_allowed(paroisse_id)) WITH CHECK(tenant_row_allowed(paroisse_id));
-- Les fidèles voient ces noms sur la page de la paroisse, sauf si elle préfère les masquer.
ALTER TABLE paroisse ADD COLUMN clergy_visible boolean NOT NULL DEFAULT true;

CREATE OR REPLACE FUNCTION audit_liturgy_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE previous jsonb='{}'; following jsonb='{}'; row_data jsonb; before_safe jsonb; after_safe jsonb;
 parish_uuid uuid; target uuid;
 fields text[]=ARRAY['public_id','paroisse_id','kind','active','choir_id','starts_at','ends_at','status','version','event_id','participant_id','role_code','code',
  'answer','served','replaces','psalm_sung','attendance_at','need','group_id','member_id','duty','started_on','ended_on'];
BEGIN
 IF TG_OP<>'INSERT' THEN previous=to_jsonb(OLD); END IF;
 IF TG_OP<>'DELETE' THEN following=to_jsonb(NEW); END IF;
 row_data=CASE WHEN TG_OP='DELETE' THEN previous ELSE following END;
 SELECT coalesce(jsonb_object_agg(key,value),'{}') INTO before_safe FROM jsonb_each(previous) WHERE key=ANY(fields);
 SELECT coalesce(jsonb_object_agg(key,value),'{}') INTO after_safe FROM jsonb_each(following) WHERE key=ANY(fields);
 SELECT public_id INTO parish_uuid FROM paroisse WHERE id=(row_data->>'paroisse_id')::bigint;
 target=coalesce(nullif(row_data->>'public_id','')::uuid,nullif(row_data->>'event_id','')::uuid,nullif(row_data->>'group_id','')::uuid,parish_uuid);
 INSERT INTO administrative_audit_event(public_id,action,target_type,target_public_id,paroisse_public_id,actor_public_id,actor_username,actor_name,details,request_id,outcome,changes)
 VALUES(gen_random_uuid(),'DB_'||TG_OP||'_'||upper(TG_TABLE_NAME),'LITURGY',target,parish_uuid,
 nullif(current_setting('app.actor_id',true),'')::uuid,'SYSTEM','Opération liturgique','source=DATABASE',nullif(current_setting('app.request_id',true),'')::uuid,'SUCCESS',jsonb_build_object('before',before_safe,'after',after_safe));
 RETURN NULL;
END $$;
CREATE TRIGGER group_member_audit AFTER INSERT OR DELETE ON liturgy_group_member FOR EACH ROW EXECUTE FUNCTION audit_liturgy_mutation();

CREATE TRIGGER clergy_member_audit AFTER INSERT OR UPDATE OR DELETE ON clergy_member FOR EACH ROW EXECUTE FUNCTION audit_liturgy_mutation();

DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='missanye_runtime') THEN
  GRANT SELECT,INSERT,DELETE ON liturgy_group_member TO missanye_runtime;
  GRANT SELECT,INSERT,UPDATE,DELETE ON clergy_member TO missanye_runtime;
 END IF;
END $$;
