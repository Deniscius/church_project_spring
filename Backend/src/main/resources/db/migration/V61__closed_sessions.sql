-- Une session fermée ne doit plus servir, même si quelqu'un en a gardé une copie.
CREATE TABLE session_fermee (
    id UUID PRIMARY KEY,
    expire_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_session_fermee_expire ON session_fermee(expire_at);

DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname='missanye_runtime') THEN
    GRANT SELECT,INSERT,DELETE ON session_fermee TO missanye_runtime;
  END IF;
END $$;
