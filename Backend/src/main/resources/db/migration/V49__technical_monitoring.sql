-- Suivi technique : aucune donnée de paroisse ni de fidèle, donc pas de RLS.
-- Une ligne par minute et par instance ; un trou dans la série signale un arrêt du serveur.
CREATE TABLE monitoring_snapshot (
 id bigserial PRIMARY KEY,
 taken_at timestamptz NOT NULL,
 instance_id uuid NOT NULL,
 started_at timestamptz NOT NULL,
 version varchar(40),
 database_ok boolean NOT NULL,
 requests integer NOT NULL,
 server_errors integer NOT NULL,
 duration_ms bigint NOT NULL,
 max_ms integer NOT NULL,
 heap_used_mb integer NOT NULL,
 heap_max_mb integer NOT NULL,
 db_active integer,
 db_max integer
);
CREATE INDEX monitoring_snapshot_date ON monitoring_snapshot(taken_at);

-- Les erreurs identiques sont regroupées : une ligne par cause, avec son nombre d'occurrences.
CREATE TABLE monitoring_incident (
 id uuid PRIMARY KEY,
 fingerprint char(64) NOT NULL UNIQUE,
 source varchar(12) NOT NULL CHECK(source IN ('SERVEUR','TACHE','NAVIGATEUR')),
 severity varchar(13) NOT NULL CHECK(severity IN ('ERREUR','AVERTISSEMENT')),
 title varchar(250) NOT NULL,
 location varchar(200) NOT NULL,
 component varchar(120) NOT NULL,
 error_type varchar(160),
 message varchar(500),
 stack text,
 version varchar(40),
 occurrences bigint NOT NULL,
 first_seen timestamptz NOT NULL,
 last_seen timestamptz NOT NULL,
 request_ids uuid[] NOT NULL DEFAULT '{}',
 resolved_at timestamptz,
 resolved_by varchar(100),
 reopened integer NOT NULL DEFAULT 0
);
CREATE INDEX monitoring_incident_open ON monitoring_incident(last_seen DESC) WHERE resolved_at IS NULL;
CREATE INDEX monitoring_incident_date ON monitoring_incident(last_seen DESC);

-- The established production runtime identity has no default grants on future tables.
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='missanye_runtime') THEN
  GRANT SELECT,INSERT,DELETE ON monitoring_snapshot TO missanye_runtime;
  GRANT SELECT,INSERT,UPDATE,DELETE ON monitoring_incident TO missanye_runtime;
  GRANT USAGE,SELECT ON SEQUENCE monitoring_snapshot_id_seq TO missanye_runtime;
 END IF;
END $$;
