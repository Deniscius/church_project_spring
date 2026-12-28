-- Chaque paroisse nomme ses quêtes et dit à quelles messes elles se font.
ALTER TABLE parish_collection_category
    ADD COLUMN active boolean NOT NULL DEFAULT true,
    ADD COLUMN moment varchar(20) NOT NULL DEFAULT 'ON_DEMAND',
    ADD COLUMN position integer NOT NULL DEFAULT 100,
    ADD CONSTRAINT ck_collection_category_moment
        CHECK (moment IN ('EVERY_MASS', 'OTHER_DAYS', 'SUNDAYS', 'FIRST_SUNDAY', 'ON_DEMAND'));

-- La « première quête » devient la quête d'offertoire. Déjà validée dans un comptage, elle garde son
-- nom dans l'historique et laisse la place à une nouvelle ligne.
INSERT INTO parish_collection_category (paroisse_id, code, label, moment, position)
SELECT k.paroisse_id, 'C_OFFERTORY', 'Quête d’offertoire', 'OTHER_DAYS', 10
FROM parish_collection_category k
WHERE k.code = 'FIRST' AND k.label = 'Première quête'
  AND EXISTS (SELECT 1 FROM parish_collection_line l
              JOIN parish_collection c ON c.public_id = l.collection_id AND c.paroisse_id = l.paroisse_id
              WHERE l.paroisse_id = k.paroisse_id AND l.category_code = k.code AND c.status = 'VALIDATED');

UPDATE parish_collection_category SET moment = 'OTHER_DAYS', position = 10 WHERE code = 'FIRST';
UPDATE parish_collection_category k SET active = false
WHERE k.code = 'FIRST'
  AND EXISTS (SELECT 1 FROM parish_collection_category n WHERE n.paroisse_id = k.paroisse_id AND n.code = 'C_OFFERTORY');
UPDATE parish_collection_category SET label = 'Quête d’offertoire'
WHERE code = 'FIRST' AND label = 'Première quête' AND active;

-- Les autres types proposés d'office et jamais comptés ne sont plus affichés ; la paroisse peut les remettre.
UPDATE parish_collection_category k SET active = false
WHERE k.code IN ('CONSTRUCTION', 'CHAPEL', 'WEEKDAY', 'ADORATION', 'FUNERAL', 'TITHE', 'OTHER')
  AND NOT EXISTS (SELECT 1 FROM parish_collection_line l WHERE l.paroisse_id = k.paroisse_id AND l.category_code = k.code);
