-- Local parish collections are independent of the online payments/payout ledger.
CREATE TABLE parish_collection_category (
 paroisse_id bigint NOT NULL REFERENCES paroisse(id), code varchar(40) NOT NULL,
 label varchar(100) NOT NULL, PRIMARY KEY(paroisse_id,code)
);
CREATE TABLE parish_collection (
 public_id uuid PRIMARY KEY, paroisse_id bigint NOT NULL REFERENCES paroisse(id),
 operation_id uuid NOT NULL, request_hash varchar(64) NOT NULL,
 collected_on date NOT NULL, title varchar(150) NOT NULL, currency varchar(3) NOT NULL DEFAULT 'XOF' CHECK(currency='XOF'),
 declared_total bigint CHECK(abs(declared_total)<=1000000000000),
 status varchar(12) NOT NULL DEFAULT 'DRAFT' CHECK(status IN ('DRAFT','SUBMITTED','VALIDATED','CANCELLED')),
 reversal_of uuid, reason varchar(250), version bigint NOT NULL DEFAULT 0,
 created_by uuid NOT NULL, prepared_by uuid NOT NULL, submitted_by uuid, validated_by uuid,
 created_at timestamptz NOT NULL DEFAULT now(), validated_at timestamptz,
 UNIQUE(public_id,paroisse_id), UNIQUE(paroisse_id,operation_id),
 FOREIGN KEY(reversal_of,paroisse_id) REFERENCES parish_collection(public_id,paroisse_id),
 CHECK(reversal_of IS NULL OR reason IS NOT NULL),
 CHECK(status<>'VALIDATED' OR (validated_by IS NOT NULL AND validated_at IS NOT NULL AND submitted_by IS NOT NULL
  AND validated_by<>created_by AND validated_by<>prepared_by AND validated_by<>submitted_by))
);
CREATE INDEX parish_collection_period ON parish_collection(paroisse_id,collected_on,status);
CREATE UNIQUE INDEX parish_collection_single_reversal ON parish_collection(reversal_of) WHERE reversal_of IS NOT NULL AND status<>'CANCELLED';
CREATE TABLE parish_collection_line (
 collection_id uuid NOT NULL, paroisse_id bigint NOT NULL, position integer NOT NULL CHECK(position>=0),
 category_code varchar(40) NOT NULL, amount bigint CHECK(amount IS NULL OR abs(amount)<=1000000000000),
 event_id uuid, celebration_time time, place varchar(150) NOT NULL,
 PRIMARY KEY(collection_id,position),
 FOREIGN KEY(collection_id,paroisse_id) REFERENCES parish_collection(public_id,paroisse_id),
 FOREIGN KEY(paroisse_id,category_code) REFERENCES parish_collection_category(paroisse_id,code),
 FOREIGN KEY(event_id,paroisse_id) REFERENCES liturgy_event(public_id,paroisse_id)
);
CREATE INDEX parish_collection_line_category ON parish_collection_line(paroisse_id,category_code);
CREATE TABLE parish_collection_closure (
 paroisse_id bigint NOT NULL REFERENCES paroisse(id), month date NOT NULL,
 closed_by uuid NOT NULL, closed_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(paroisse_id,month), CHECK(extract(day FROM month)=1)
);
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['parish_collection_category','parish_collection','parish_collection_line','parish_collection_closure'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY tenant_isolation ON %I USING(tenant_row_allowed(paroisse_id)) WITH CHECK(tenant_row_allowed(paroisse_id))',t);
 END LOOP;
END $$;
CREATE FUNCTION protect_collection_header() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE actual_total numeric; unfinished bigint; line_count bigint; original parish_collection;
BEGIN
 IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Collections must be retained'; END IF;
 PERFORM pg_advisory_xact_lock(NEW.paroisse_id);
 IF TG_OP='UPDATE' THEN
  IF OLD.status='VALIDATED' OR OLD.status='CANCELLED' THEN RAISE EXCEPTION 'Final collections are immutable'; END IF;
  IF NEW.public_id<>OLD.public_id OR NEW.paroisse_id<>OLD.paroisse_id OR NEW.operation_id<>OLD.operation_id
   OR NEW.request_hash<>OLD.request_hash OR NEW.created_by<>OLD.created_by OR NEW.reversal_of IS DISTINCT FROM OLD.reversal_of THEN
   RAISE EXCEPTION 'Collection identity is immutable';
  END IF;
  IF EXISTS(SELECT 1 FROM parish_collection_closure WHERE paroisse_id=OLD.paroisse_id AND month=date_trunc('month',OLD.collected_on)::date) THEN RAISE EXCEPTION 'Period closed'; END IF;
 END IF;
 IF EXISTS(SELECT 1 FROM parish_collection_closure WHERE paroisse_id=NEW.paroisse_id AND month=date_trunc('month',NEW.collected_on)::date) THEN RAISE EXCEPTION 'Period closed'; END IF;
 IF NEW.reversal_of IS NULL AND NEW.declared_total<0 THEN RAISE EXCEPTION 'Negative ordinary collection'; END IF;
 IF NEW.status IN ('SUBMITTED','VALIDATED') THEN
  SELECT count(*),count(*) FILTER(WHERE amount IS NULL),sum(amount) INTO line_count,unfinished,actual_total FROM parish_collection_line WHERE collection_id=NEW.public_id AND paroisse_id=NEW.paroisse_id;
  IF line_count=0 OR unfinished>0 OR NEW.declared_total IS NULL OR actual_total<>NEW.declared_total OR abs(actual_total)>1000000000000 THEN RAISE EXCEPTION 'Collection is not reconciled'; END IF;
  IF NEW.reversal_of IS NOT NULL THEN
   SELECT * INTO STRICT original FROM parish_collection WHERE public_id=NEW.reversal_of AND paroisse_id=NEW.paroisse_id;
   IF original.status<>'VALIDATED' OR original.reversal_of IS NOT NULL OR NEW.collected_on<original.collected_on OR NEW.declared_total<>-original.declared_total THEN RAISE EXCEPTION 'Invalid reversal reference'; END IF;
   IF line_count<>(SELECT count(*) FROM parish_collection_line WHERE collection_id=original.public_id AND paroisse_id=NEW.paroisse_id)
    OR EXISTS(SELECT 1 FROM parish_collection_line a LEFT JOIN parish_collection_line b ON b.collection_id=NEW.public_id AND b.paroisse_id=a.paroisse_id AND b.position=a.position WHERE a.collection_id=original.public_id AND a.paroisse_id=NEW.paroisse_id AND (b.amount IS DISTINCT FROM -a.amount OR b.category_code IS DISTINCT FROM a.category_code OR b.celebration_time IS DISTINCT FROM a.celebration_time OR b.place IS DISTINCT FROM a.place OR b.event_id IS NOT NULL)) THEN RAISE EXCEPTION 'Reversal lines do not match original'; END IF;
  END IF;
  IF NEW.collected_on>(now() AT TIME ZONE 'Africa/Lome')::date THEN RAISE EXCEPTION 'Collection date is in the future'; END IF;
  IF NEW.status='VALIDATED' AND (TG_OP='INSERT' OR OLD.status<>'SUBMITTED') THEN RAISE EXCEPTION 'Submit before validation'; END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER protect_collection_header BEFORE INSERT OR UPDATE OR DELETE ON parish_collection FOR EACH ROW EXECUTE FUNCTION protect_collection_header();
CREATE FUNCTION protect_collection_line() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE row_data parish_collection_line; parent parish_collection;
BEGIN
 row_data=CASE WHEN TG_OP='DELETE' THEN OLD ELSE NEW END;
 PERFORM pg_advisory_xact_lock(row_data.paroisse_id);
 SELECT * INTO STRICT parent FROM parish_collection WHERE public_id=row_data.collection_id AND paroisse_id=row_data.paroisse_id FOR UPDATE;
 IF parent.status<>'DRAFT' OR EXISTS(SELECT 1 FROM parish_collection_closure WHERE paroisse_id=parent.paroisse_id AND month=date_trunc('month',parent.collected_on)::date) THEN RAISE EXCEPTION 'Collection lines are immutable'; END IF;
 IF TG_OP='UPDATE' AND (NEW.collection_id<>OLD.collection_id OR NEW.paroisse_id<>OLD.paroisse_id) THEN RAISE EXCEPTION 'Cannot move collection lines'; END IF;
 IF TG_OP<>'DELETE' AND ((parent.reversal_of IS NULL AND NEW.amount<0) OR (parent.reversal_of IS NOT NULL AND NEW.amount>0)) THEN RAISE EXCEPTION 'Invalid collection amount sign'; END IF;
 RETURN row_data;
END $$;
CREATE TRIGGER protect_collection_line BEFORE INSERT OR UPDATE OR DELETE ON parish_collection_line FOR EACH ROW EXECUTE FUNCTION protect_collection_line();
CREATE FUNCTION protect_collection_closure() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_OP<>'INSERT' THEN RAISE EXCEPTION 'Closure is immutable'; END IF;
 PERFORM pg_advisory_xact_lock(NEW.paroisse_id);
 IF NEW.month>=date_trunc('month',now() AT TIME ZONE 'Africa/Lome')::date THEN RAISE EXCEPTION 'Only past months can be closed'; END IF;
 IF EXISTS(SELECT 1 FROM parish_collection WHERE paroisse_id=NEW.paroisse_id AND date_trunc('month',collected_on)::date=NEW.month AND status IN ('DRAFT','SUBMITTED')) THEN RAISE EXCEPTION 'Unfinished collections'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER protect_collection_closure BEFORE INSERT OR UPDATE OR DELETE ON parish_collection_closure FOR EACH ROW EXECUTE FUNCTION protect_collection_closure();
-- Audit only accounting metadata, never free-text titles, reasons or contacts.
CREATE FUNCTION audit_collection_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE previous jsonb='{}'; following jsonb='{}'; row_data jsonb; before_safe jsonb; after_safe jsonb; parish_uuid uuid; target uuid;
 fields text[]=ARRAY['public_id','paroisse_id','collected_on','status','version','declared_total','amount','category_code','event_id','celebration_time','reversal_of','created_by','prepared_by','submitted_by','validated_by','month','closed_by'];
BEGIN
 IF TG_OP<>'INSERT' THEN previous=to_jsonb(OLD); END IF;
 IF TG_OP<>'DELETE' THEN following=to_jsonb(NEW); END IF;
 row_data=CASE WHEN TG_OP='DELETE' THEN previous ELSE following END;
 SELECT coalesce(jsonb_object_agg(key,value),'{}') INTO before_safe FROM jsonb_each(previous) WHERE key=ANY(fields);
 SELECT coalesce(jsonb_object_agg(key,value),'{}') INTO after_safe FROM jsonb_each(following) WHERE key=ANY(fields);
 SELECT public_id INTO parish_uuid FROM paroisse WHERE id=(row_data->>'paroisse_id')::bigint;
 target=coalesce(nullif(row_data->>'public_id','')::uuid,nullif(row_data->>'collection_id','')::uuid,parish_uuid);
 INSERT INTO administrative_audit_event(public_id,action,target_type,target_public_id,paroisse_public_id,actor_public_id,actor_username,actor_name,details,request_id,outcome,changes)
 VALUES(gen_random_uuid(),'DB_'||TG_OP||'_'||upper(TG_TABLE_NAME),'COLLECTION',target,parish_uuid,nullif(current_setting('app.actor_id',true),'')::uuid,'SYSTEM','Opération de quête','source=DATABASE',nullif(current_setting('app.request_id',true),'')::uuid,'SUCCESS',jsonb_build_object('before',before_safe,'after',after_safe));
 RETURN NULL;
END $$;
CREATE TRIGGER collection_header_audit AFTER INSERT OR UPDATE OR DELETE ON parish_collection FOR EACH ROW EXECUTE FUNCTION audit_collection_mutation();
CREATE TRIGGER collection_line_audit AFTER INSERT OR UPDATE OR DELETE ON parish_collection_line FOR EACH ROW EXECUTE FUNCTION audit_collection_mutation();
CREATE TRIGGER collection_closure_audit AFTER INSERT ON parish_collection_closure FOR EACH ROW EXECUTE FUNCTION audit_collection_mutation();
CREATE FUNCTION protect_collection_category() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 PERFORM pg_advisory_xact_lock(OLD.paroisse_id);
 IF TG_OP='DELETE' OR (NEW.label IS DISTINCT FROM OLD.label AND EXISTS(SELECT 1 FROM parish_collection_line l JOIN parish_collection c ON c.public_id=l.collection_id AND c.paroisse_id=l.paroisse_id WHERE l.paroisse_id=OLD.paroisse_id AND l.category_code=OLD.code AND c.status='VALIDATED')) THEN RAISE EXCEPTION 'Used collection categories must be retained'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER collection_category_guard BEFORE UPDATE OR DELETE ON parish_collection_category FOR EACH ROW EXECUTE FUNCTION protect_collection_category();
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='missanye_runtime') THEN
  GRANT SELECT,INSERT,UPDATE ON parish_collection_category,parish_collection TO missanye_runtime;
  GRANT SELECT,INSERT,UPDATE,DELETE ON parish_collection_line TO missanye_runtime;
  GRANT SELECT,INSERT ON parish_collection_closure TO missanye_runtime;
 END IF;
END $$;
