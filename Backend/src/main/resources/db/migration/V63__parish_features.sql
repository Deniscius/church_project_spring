-- La plateforme ouvre chaque nouveauté paroisse par paroisse ; fermée, la paroisse garde ses menus et ses écrans.
-- Vie de la paroisse : menus regroupés, agenda commun et programmes des groupes.
ALTER TABLE paroisse ADD COLUMN parish_life boolean NOT NULL DEFAULT false;
-- Catéchèse : réglage à part, car elle concerne des enfants.
ALTER TABLE paroisse ADD COLUMN catechism boolean NOT NULL DEFAULT false;

-- Le catéchiste a son propre compte et ne voit que ses groupes.
ALTER TABLE users DROP CONSTRAINT ck_users_role;
ALTER TABLE users ADD CONSTRAINT ck_users_role
    CHECK (role IN ('SECRETAIRE', 'CURE', 'VICAIRE', 'CATECHISTE', 'ADMIN', 'COMPTABLE_LOCAL', 'COMPTABLE', 'SUPER_ADMIN'));
ALTER TABLE paroisse_access DROP CONSTRAINT ck_paroisse_access_role;
ALTER TABLE paroisse_access ADD CONSTRAINT ck_paroisse_access_role
    CHECK (role_paroisse IN ('ADMIN', 'GESTIONNAIRE', 'VICAIRE', 'CATECHISTE', 'SECRETAIRE', 'CONSULTATION'));
