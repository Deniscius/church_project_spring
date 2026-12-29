-- Chaque demande de virement garde la personne qui l'a faite. Les anciennes demandes restent sans nom.
ALTER TABLE demande_reversement ADD COLUMN demande_par_public_id uuid;
ALTER TABLE demande_reversement ADD COLUMN demande_par_nom varchar(200);
