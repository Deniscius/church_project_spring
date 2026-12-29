-- SMS transactionnels. Le contenu est chiffré, puis effacé une fois le message traité.
CREATE TABLE sms_message (
 id uuid PRIMARY KEY,
 reference varchar(100) NOT NULL UNIQUE,
 payload bytea,
 state varchar(12) NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','SENDING','SENT','DEAD')),
 attempts integer NOT NULL DEFAULT 0,
 available_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
 lease_until timestamptz,
 created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
 finished_at timestamptz,
 last_error varchar(100)
);
CREATE INDEX sms_message_ready ON sms_message(available_at) WHERE state='PENDING';
CREATE INDEX sms_message_created ON sms_message(created_at);
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='missanye_runtime') THEN
  GRANT SELECT,INSERT,UPDATE ON sms_message TO missanye_runtime;
 END IF;
END $$;
