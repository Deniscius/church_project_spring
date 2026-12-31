-- La catéchèse : groupes, inscriptions, appel et sacrements. Chaque ligne appartient à une paroisse.
-- Une année de catéchèse porte le numéro de son début : 2026 pour 2026-2027.
CREATE TABLE catechism_setting (
 paroisse_id bigint PRIMARY KEY REFERENCES paroisse(id),
 communion_years smallint NOT NULL DEFAULT 3 CHECK(communion_years BETWEEN 1 AND 6),
 confirmation_years smallint NOT NULL DEFAULT 1 CHECK(confirmation_years BETWEEN 1 AND 6),
 adult_years smallint NOT NULL DEFAULT 1 CHECK(adult_years BETWEEN 1 AND 6)
);
CREATE TABLE catechism_year (
 paroisse_id bigint NOT NULL REFERENCES paroisse(id), school_year integer NOT NULL CHECK(school_year BETWEEN 2000 AND 2100),
 starts_on date NOT NULL, ends_on date NOT NULL, CHECK(ends_on>starts_on),
 PRIMARY KEY(paroisse_id,school_year)
);
CREATE TABLE catechism_group (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL, school_year integer NOT NULL,
 path varchar(15) NOT NULL CHECK(path IN ('COMMUNION','CONFIRMATION','ADULT')), step smallint NOT NULL CHECK(step BETWEEN 1 AND 6),
 name varchar(80) NOT NULL, weekday varchar(10) CHECK(weekday IN ('MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY','SATURDAY','SUNDAY')),
 at_time time, duration_minutes integer NOT NULL DEFAULT 60 CHECK(duration_minutes BETWEEN 15 AND 480), place varchar(120),
 version bigint NOT NULL DEFAULT 0,
 UNIQUE(public_id,paroisse_id), UNIQUE(public_id,school_year),
 FOREIGN KEY(paroisse_id,school_year) REFERENCES catechism_year(paroisse_id,school_year)
);
CREATE INDEX catechism_group_year ON catechism_group(paroisse_id,school_year);

CREATE TABLE catechism_person (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL REFERENCES paroisse(id),
 last_name varchar(100) NOT NULL, first_names varchar(150) NOT NULL, birth_date date,
 baptism varchar(8) NOT NULL CHECK(baptism IN ('YES','NO','UNKNOWN')), baptised_on date, baptised_at varchar(150),
 guardian_name varchar(150), guardian_phone varchar(30), guardian_consent boolean NOT NULL DEFAULT false,
 left_on date, left_reason varchar(200),
 version bigint NOT NULL DEFAULT 0,
 UNIQUE(public_id,paroisse_id)
);
CREATE INDEX catechism_person_name ON catechism_person(paroisse_id,last_name,first_names);

CREATE TABLE catechism_enrolment (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL, person_id uuid NOT NULL, school_year integer NOT NULL, group_id uuid NOT NULL,
 result varchar(8) CHECK(result IN ('PASSED','REPEAT')),
 UNIQUE(person_id,school_year),
 FOREIGN KEY(person_id,paroisse_id) REFERENCES catechism_person(public_id,paroisse_id) ON DELETE CASCADE,
 FOREIGN KEY(group_id,paroisse_id) REFERENCES catechism_group(public_id,paroisse_id),
 FOREIGN KEY(group_id,school_year) REFERENCES catechism_group(public_id,school_year)
);
CREATE INDEX catechism_enrolment_group ON catechism_enrolment(group_id);

-- Un catéchiste sans compte s'inscrit aussi ; avec un compte, il fait lui-même l'appel de ses groupes.
CREATE TABLE catechism_teacher (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL REFERENCES paroisse(id), name varchar(150) NOT NULL, phone varchar(30),
 user_public_id uuid, active boolean NOT NULL DEFAULT true, version bigint NOT NULL DEFAULT 0,
 UNIQUE(public_id,paroisse_id), UNIQUE(paroisse_id,user_public_id)
);
CREATE TABLE catechism_group_teacher (
 group_id uuid NOT NULL, teacher_id uuid NOT NULL, paroisse_id bigint NOT NULL, PRIMARY KEY(group_id,teacher_id),
 FOREIGN KEY(group_id,paroisse_id) REFERENCES catechism_group(public_id,paroisse_id) ON DELETE CASCADE,
 FOREIGN KEY(teacher_id,paroisse_id) REFERENCES catechism_teacher(public_id,paroisse_id)
);
CREATE INDEX catechism_group_teacher_teacher ON catechism_group_teacher(teacher_id);

CREATE TABLE catechism_session (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL, group_id uuid NOT NULL, held_on date NOT NULL,
 taken_by varchar(200), taken_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(group_id,held_on), UNIQUE(public_id,paroisse_id),
 FOREIGN KEY(group_id,paroisse_id) REFERENCES catechism_group(public_id,paroisse_id)
);
CREATE TABLE catechism_attendance (
 session_id uuid NOT NULL, person_id uuid NOT NULL, paroisse_id bigint NOT NULL, present boolean NOT NULL, PRIMARY KEY(session_id,person_id),
 FOREIGN KEY(session_id,paroisse_id) REFERENCES catechism_session(public_id,paroisse_id) ON DELETE CASCADE,
 FOREIGN KEY(person_id,paroisse_id) REFERENCES catechism_person(public_id,paroisse_id)
);
CREATE INDEX catechism_attendance_person ON catechism_attendance(person_id);

-- Admis par le curé, puis reçu le jour de la célébration.
CREATE TABLE catechism_sacrament (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL, person_id uuid NOT NULL,
 kind varchar(12) NOT NULL CHECK(kind IN ('BAPTISM','COMMUNION','CONFIRMATION')),
 school_year integer NOT NULL, admitted_by varchar(200) NOT NULL, admitted_at timestamptz NOT NULL DEFAULT now(), received_on date,
 UNIQUE(person_id,kind),
 FOREIGN KEY(person_id,paroisse_id) REFERENCES catechism_person(public_id,paroisse_id)
);

-- Le journal garde qui a fait quoi et sur quelle fiche, jamais le nom d'un enfant ni son dossier.
CREATE FUNCTION audit_catechism_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE data jsonb; parish_uuid uuid; safe jsonb;
 fields text[]=ARRAY['school_year','path','step','group_id','kind','result','received_on','version'];
BEGIN
 data=CASE WHEN TG_OP='DELETE' THEN to_jsonb(OLD) ELSE to_jsonb(NEW) END;
 SELECT public_id INTO parish_uuid FROM paroisse WHERE id=(data->>'paroisse_id')::bigint;
 SELECT coalesce(jsonb_object_agg(key,value),'{}') INTO safe FROM jsonb_each(data) WHERE key=ANY(fields);
 INSERT INTO administrative_audit_event(public_id,action,target_type,target_public_id,paroisse_public_id,actor_public_id,actor_username,actor_name,details,request_id,outcome,changes)
 VALUES(gen_random_uuid(),'DB_'||TG_OP||'_'||upper(TG_TABLE_NAME),'CATECHISM',coalesce(nullif(data->>'person_id','')::uuid,nullif(data->>'public_id','')::uuid,parish_uuid),parish_uuid,
 nullif(current_setting('app.actor_id',true),'')::uuid,'SYSTEM','Opération de catéchèse','source=DATABASE',nullif(current_setting('app.request_id',true),'')::uuid,'SUCCESS',safe);
 RETURN NULL;
END $$;

DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['catechism_setting','catechism_year','catechism_group','catechism_person','catechism_enrolment','catechism_teacher','catechism_group_teacher','catechism_session','catechism_attendance','catechism_sacrament'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY tenant_isolation ON %I USING(tenant_row_allowed(paroisse_id)) WITH CHECK(tenant_row_allowed(paroisse_id))',t);
  -- Une présence n'est pas un acte : l'appel lui-même est tracé.
  IF t NOT IN ('catechism_attendance','catechism_group_teacher') THEN
   EXECUTE format('CREATE TRIGGER catechism_mutation_audit AFTER INSERT OR UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION audit_catechism_mutation()',t);
  END IF;
 END LOOP;
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='missanye_runtime') THEN
  GRANT SELECT,INSERT,UPDATE ON catechism_setting,catechism_year,catechism_teacher TO missanye_runtime;
  GRANT SELECT,INSERT,UPDATE,DELETE ON catechism_group,catechism_person,catechism_enrolment,catechism_group_teacher,catechism_session,catechism_attendance,catechism_sacrament TO missanye_runtime;
 END IF;
END $$;
