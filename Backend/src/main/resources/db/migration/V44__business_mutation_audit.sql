-- Database-level coverage for sensitive state changes, including direct SQL.
-- Explicit allowlist: never copy free text, names, contacts, secrets, URLs or banking references.
ALTER TABLE administrative_audit_event ADD COLUMN changes jsonb;

CREATE FUNCTION audit_business_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE previous jsonb='{}'; following jsonb='{}'; row_data jsonb;
    before_safe jsonb; after_safe jsonb; target uuid; parish bigint; parish_uuid uuid;
    actor uuid=nullif(current_setting('app.actor_id',true),'')::uuid;
    actor_login text; actor_label text;
    fields text[]=ARRAY['role','is_global','is_active','status_del','user_id','paroisse_id','role_paroisse','active',
        'type_demande_id','forfait_tarif_id','horaire_id','type_paiement_id','demande_id','facture_id',
        'montant','montant_forfait','montant_charge','montant_net','montant_frais','solde_disponible','solde_en_attente',
        'statut','statut_demande','statut_validation','statut_paiement','type_ecriture','provider','plan',
        'nature_forfait','date_celebration','heure_personnalisee','heure_celebration','jour_semaine',
        'date_specifique','ordre','celebre','celebre_at','nombre_celebration','nombre_jour','jour_autorise'];
BEGIN
    IF TG_OP<>'INSERT' THEN previous=to_jsonb(OLD); END IF;
    IF TG_OP<>'DELETE' THEN following=to_jsonb(NEW); END IF;
    SELECT coalesce(jsonb_object_agg(key,value),'{}') INTO before_safe FROM jsonb_each(previous) WHERE key=ANY(fields);
    SELECT coalesce(jsonb_object_agg(key,value),'{}') INTO after_safe FROM jsonb_each(following) WHERE key=ANY(fields);
    IF TG_OP='UPDATE' AND TG_TABLE_NAME='users' THEN
        IF previous->'password' IS DISTINCT FROM following->'password' THEN
            before_safe=before_safe||jsonb_build_object('password_changed',false);
            after_safe=after_safe||jsonb_build_object('password_changed',true);
        END IF;
        IF previous->'username' IS DISTINCT FROM following->'username' THEN
            before_safe=before_safe||jsonb_build_object('username_changed',false);
            after_safe=after_safe||jsonb_build_object('username_changed',true);
        END IF;
    END IF;
    IF TG_OP='UPDATE' AND before_safe=after_safe THEN RETURN NULL; END IF;
    row_data=CASE WHEN TG_OP='DELETE' THEN previous ELSE following END;
    target=nullif(row_data->>'public_id','')::uuid;
    parish=nullif(row_data->>'paroisse_id','')::bigint;
    IF TG_TABLE_NAME='type_demande_jour_autorise' THEN
        SELECT public_id,paroisse_id INTO target,parish FROM type_demande WHERE id=(row_data->>'type_demande_id')::bigint;
    ELSIF TG_TABLE_NAME='forfait_tarif_jour_autorise' THEN
        SELECT public_id,paroisse_id INTO target,parish FROM forfait_tarif WHERE id=(row_data->>'forfait_tarif_id')::bigint;
    ELSIF TG_TABLE_NAME='facture' THEN
        SELECT paroisse_id INTO parish FROM demande WHERE id=(row_data->>'demande_id')::bigint;
    ELSIF TG_TABLE_NAME='details_paiement' THEN
        SELECT d.paroisse_id INTO parish FROM facture f JOIN demande d ON d.id=f.demande_id WHERE f.id=(row_data->>'facture_id')::bigint;
    ELSIF TG_TABLE_NAME='chorale_invitation' THEN
        SELECT paroisse_id INTO parish FROM chorale WHERE id=(row_data->>'chorale_id')::bigint;
    END IF;
    IF parish IS NOT NULL THEN SELECT public_id INTO parish_uuid FROM paroisse WHERE id=parish; END IF;
    IF actor IS NOT NULL THEN
        SELECT username,left(concat(prenom,' ',nom),160) INTO actor_login,actor_label FROM users WHERE public_id=actor;
    END IF;
    INSERT INTO administrative_audit_event(public_id,action,target_type,target_public_id,paroisse_public_id,
        actor_public_id,actor_username,actor_name,details,request_id,outcome,changes)
    VALUES(gen_random_uuid(),'DB_'||TG_OP||'_'||upper(TG_TABLE_NAME),upper(TG_TABLE_NAME),coalesce(target,gen_random_uuid()),parish_uuid,
        actor,left(coalesce(actor_login,'SYSTEM'),100),coalesce(actor_label,'Opération SQL'),
        'source=DATABASE; operation='||TG_OP,
        nullif(current_setting('app.request_id',true),'')::uuid,'SUCCESS',
        jsonb_build_object('before',before_safe,'after',after_safe));
    RETURN NULL;
END $$;

DO $$ DECLARE business_table text;
BEGIN
    FOREACH business_table IN ARRAY ARRAY['users','paroisse_access','type_demande','forfait_tarif','horaire',
        'type_demande_jour_autorise','forfait_tarif_jour_autorise','demande','demande_date','facture',
        'details_paiement','compte_paroisse','ecriture_comptable','demande_reversement','paroisse_abonnement',
        'chorale','chorale_invitation'] LOOP
        EXECUTE format('CREATE TRIGGER business_mutation_audit AFTER INSERT OR UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION audit_business_mutation()',business_table);
    END LOOP;
END $$;
