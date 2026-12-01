-- Protect history against accidental or application-level SQL changes.
-- A database owner can still disable triggers: use a separate runtime role.
CREATE FUNCTION reject_administrative_audit_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Administrative audit history is append-only'
        USING ERRCODE = '42501';
END;
$$;

CREATE TRIGGER administrative_audit_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON administrative_audit_event
    FOR EACH STATEMENT EXECUTE FUNCTION reject_administrative_audit_mutation();

ALTER TABLE administrative_audit_event
    ENABLE ALWAYS TRIGGER administrative_audit_append_only;
