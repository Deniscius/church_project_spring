-- Copie durable des logos et des pièces d'inscription : le disque de l'hébergeur s'efface à chaque redémarrage.
CREATE TABLE stored_file (
 path varchar(300) PRIMARY KEY,
 content bytea NOT NULL,
 created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);
-- Images et PDF sont déjà compressés.
ALTER TABLE stored_file ALTER COLUMN content SET STORAGE EXTERNAL;
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='missanye_runtime') THEN
  GRANT SELECT,INSERT,DELETE ON stored_file TO missanye_runtime;
 END IF;
END $$;
