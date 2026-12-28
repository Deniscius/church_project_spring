-- Chacun utilise sa propre adresse e-mail ; elle est confirmée par un code reçu à cette adresse.
ALTER TABLE users ADD COLUMN email_verified_at timestamp;
ALTER TABLE paroisse ADD COLUMN email_verified_at timestamp;

-- Une seule demande en cours par compte ou par paroisse. L'adresse actuelle reste valable jusqu'à la confirmation.
CREATE TABLE email_confirmation (
    owner_type varchar(10) NOT NULL CHECK (owner_type IN ('USER', 'PARISH')),
    owner_public_id uuid NOT NULL,
    email varchar(150) NOT NULL,
    code_hash varchar(100) NOT NULL,
    expires_at timestamp NOT NULL,
    attempts integer NOT NULL DEFAULT 0,
    sent_at timestamp NOT NULL,
    window_start timestamp NOT NULL,
    sends integer NOT NULL DEFAULT 1,
    PRIMARY KEY (owner_type, owner_public_id)
);
