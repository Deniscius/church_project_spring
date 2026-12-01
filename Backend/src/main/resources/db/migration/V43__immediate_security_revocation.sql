-- Security stamps are serialized by PostgreSQL row locks, including edits outside Java.
CREATE FUNCTION maintain_user_security_stamp() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF ROW(NEW.role,NEW.is_global,NEW.is_active,NEW.status_del,NEW.password,NEW.username)
       IS DISTINCT FROM ROW(OLD.role,OLD.is_global,OLD.is_active,OLD.status_del,OLD.password,OLD.username) THEN
        NEW.token_version=OLD.token_version+1;
    ELSE
        NEW.token_version=greatest(OLD.token_version,NEW.token_version);
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER users_security_stamp BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION maintain_user_security_stamp();

CREATE FUNCTION revoke_tokens_on_parish_access_change() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE old_user bigint; new_user bigint;
BEGIN
    IF TG_OP='UPDATE' AND NEW IS NOT DISTINCT FROM OLD THEN RETURN NEW; END IF;
    IF TG_OP<>'INSERT' THEN old_user=OLD.user_id; END IF;
    IF TG_OP<>'DELETE' THEN new_user=NEW.user_id; END IF;
    -- Deterministic order when an assignment changes owner.
    PERFORM 1 FROM users WHERE id IN (old_user,new_user) ORDER BY id FOR UPDATE;
    UPDATE users SET token_version=token_version+1 WHERE id IN (old_user,new_user);
    RETURN NULL;
END $$;
CREATE TRIGGER parish_access_security_stamp AFTER INSERT OR UPDATE OR DELETE ON paroisse_access
    FOR EACH ROW EXECUTE FUNCTION revoke_tokens_on_parish_access_change();
