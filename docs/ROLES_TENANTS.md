# Super Admin, tenants et intervention

Missanye sépare clairement la **plateforme** (exploitation SaaS) et les **paroisses** (travail quotidien local).

## Qui fait quoi

| Acteur | Portée | Usage normal |
|--------|--------|--------------|
| **SUPER_ADMIN** | Tous les tenants + paramètres plateforme | À faire, paroisses, inscriptions, utilisateurs et accès, doyennés, finances (lecture), catalogue modèle |
| **COMPTABLE** (plateforme) | Finances SaaS + catalogue | Abonnements, reversements, catalogue |
| **ADMIN / SECRÉTAIRE / CURÉ / VICAIRE / COMPTABLE_LOCAL** | **Une** paroisse | Demandes, horaires, équipe, trésorerie locale, etc. |

Le Super Admin **n’est pas** l’opérateur quotidien d’une paroisse. L’équipe locale (ADMIN, etc.) gère le jour à jour.

## Mode plateforme (défaut Super Admin)

- Menu **Plateforme** uniquement.
- Aucun tenant « opérationnel » sélectionné (ou catalogue modèle uniquement).
- Écrans : paroisses, inscriptions, utilisateurs, accès, doyennés, etc.

## Mode intervention (ponctuel)

Quand un souci l’exige (données bloquées, accès, config, paiement, etc.) :

1. Choisir la paroisse dans la liste « Aider une paroisse », en haut du menu.
2. Un bandeau **Intervention** rappelle le contexte.
3. Le menu montre les écrans de la paroisse utiles au diagnostic et à la correction.
4. **Quitter** ramène à la plateforme.

Les actions en intervention **impactent réellement** le tenant choisi. Le Super Admin y consulte les demandes et les paiements, mais ne les traite pas : c'est le travail du secrétariat.

## Nominations et départs

- Une personne n'a qu'une paroisse active. Tout changement d'accès coupe ses sessions ouvertes.
- L'administrateur de la paroisse met fin à l'accès (« Quitte la paroisse ») ; le compte est gardé, sans paroisse et bloqué.
- Seule la plateforme nomme dans une autre paroisse : `POST /admin/users/{id}/nomination`. Même identifiant, même mot de passe, nouveau rôle.
- Le dernier administrateur d'une paroisse ne peut pas partir avant qu'un autre soit désigné.
- Les passages restent consultables : parcours de la personne (plateforme) et « Ont quitté la paroisse » (paroisse).

## Demandes, caisse et stagiaires

| Rôle | Demandes | Espèces |
|------|----------|---------|
| `SECRETAIRE` | enregistre, corrige, change le jour (`demand:edit`, `demand-date:manage`) | encaisse et clôture sa caisse (`payment:manage`) |
| `CURE`, `VICAIRE` | accepte ou refuse les messes spéciales (`demand:validate`) | aucun accès |
| `COMPTABLE_LOCAL` | consulte | reçoit l'argent ou renvoie la caisse (`treasury:manage`) |
| `ADMIN` | consulte, annule une demande non payée (`demand:delete`) | consulte, annule un encaissement fait par erreur (`payment:delete`) |
| `SUPER_ADMIN` | consulte | consulte |

- Chaque paiement en espèces entre dans la caisse de la personne qui l'a reçu, même si un collègue le transmet depuis l'application Windows (`recordedBy`).
- Clôture : la secrétaire compte ; un écart demande une explication. Le comptable confirme ou renvoie. Personne ne reçoit une caisse clôturée par soi-même. Une fois l'argent compté, le paiement ne change plus (déclencheurs de la migration V59).
- La caisse d'une personne partie, bloquée ou en fin de stage peut être clôturée par une autre secrétaire.
- Un encaissement déjà compté ne s'annule pas : le comptable renvoie d'abord la caisse.
- Les espèces encaissées avant la migration V59 ne figurent dans aucune caisse à remettre.
- Vicaire : rôle `VICAIRE` (migration V60), mêmes droits que `CURE`, tracés à son nom. Seule l'admission aux sacrements reste au curé.
- Catéchiste : rôle `CATECHISTE` (migration V63), seulement l'appel et la liste de ses groupes, et l'agenda. Possible uniquement là où la catéchèse est ouverte.
- Les avis de virement et de changement de compte bancaire restent adressés au curé.
- Le titre dans la paroisse (`role_paroisse`) est toujours déduit du rôle du compte.
- Stagiaire : compte `SECRETAIRE` avec `users.stage_fin` (un an au plus). Mêmes droits, tracés à son nom. L'accès s'arrête après ce jour, sessions ouvertes et connexion Windows hors ligne comprises. Retirer la date en fait un compte ordinaire.
- Le reçu porte le nom du compte qui a enregistré la demande et de celui qui a encaissé.

## Virements et historique

- `treasury:manage` appartient à `COMPTABLE_LOCAL` seul : il demande le virement. `ADMIN` indique le compte bancaire (`parish-settings:manage`) et voit la trésorerie, mais ne demande rien.
- La demande garde le nom du demandeur. Le contact de la paroisse, le curé, l'administrateur et la plateforme sont prévenus par e-mail. Un changement de compte bancaire est aussi signalé.
- `parish-history:read` (`ADMIN`, `CURE`, `VICAIRE`, `COMPTABLE_LOCAL`) ouvre « Historique » : `GET /administrative-audit/paroisses/{parishId}`. La base ne montre à une paroisse que ses propres lignes, sans détail technique ni texte d'intention.

## Densité UI admin

L’espace admin applique `--scale: 0.95` (−5 %) via `.admin-shell`. Le site public reste à 16px.

## Rôles applicatifs vs libellés paroisse

- **UserRole** (`users.role`) : droits réels (menus, API).
- **RoleParoisse** (`paroisse_access.role_paroisse`) : libellé d’équipe dans une paroisse — affichage, pas la source d’autorisation applicative actuelle.

## Règle produit

> Super Admin = contrôle de la plateforme + **intervention** si besoin.  
> Tenant local = **exploitation** de la paroisse.
