-- V52 a créé cette table sans en donner l'accès au compte utilisé en production.
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='missanye_runtime') THEN
  GRANT SELECT,INSERT,UPDATE,DELETE ON email_confirmation TO missanye_runtime;
 END IF;
END $$;
