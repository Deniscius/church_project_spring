-- Le vicaire, collaborateur direct du curé, a son propre compte et les mêmes droits que lui.
ALTER TABLE users DROP CONSTRAINT ck_users_role;
ALTER TABLE users ADD CONSTRAINT ck_users_role
    CHECK (role IN ('SECRETAIRE', 'CURE', 'VICAIRE', 'ADMIN', 'COMPTABLE_LOCAL', 'COMPTABLE', 'SUPER_ADMIN'));

ALTER TABLE paroisse_access DROP CONSTRAINT ck_paroisse_access_role;
ALTER TABLE paroisse_access ADD CONSTRAINT ck_paroisse_access_role
    CHECK (role_paroisse IN ('ADMIN', 'GESTIONNAIRE', 'VICAIRE', 'SECRETAIRE', 'CONSULTATION'));
