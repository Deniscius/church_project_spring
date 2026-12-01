# Quêtes et recettes — lot 2

Livraison locale sur `feat/parish-collections`. Aucun push, déploiement, import des documents Word ou changement de données de production n’est effectué pour ce lot.

## Parcours livré

Le web ajoute **Quêtes et recettes** dans le menu paroissial, route `/admin/quetes`.

1. Choisir le mois puis créer un comptage en brouillon avec une date de recette et un libellé.
2. Ajouter les lignes : catégorie, montant entier en F CFA, lieu, heure facultative et célébration datée facultative. Les montants vides restent inconnus ; zéro est une valeur renseignée.
3. Renseigner le total du comptage physique. La soumission nécessite toutes les lignes renseignées et une égalité exacte entre leur somme et ce total. Les recettes futures restent en brouillon.
4. Soumettre au contrôle. Une autre personne autorisée valide, ou renvoie un comptage ordinaire en brouillon avec motif.
5. Clôturer un mois terminé, uniquement après validation ou annulation des comptages en attente. La clôture est définitive dans cette version.
6. Corriger une recette validée par contre-écriture : les lignes opposées sont créées dans une période ouverte, puis soumises à une nouvelle validation indépendante. Saisir séparément le comptage correct. L’original et les rapports des mois clôturés restent conservés ; la correction apparaît à sa date de comptabilisation.

Une contre-écriture annulée avant validation permet d’en préparer une nouvelle. Une seule contre-écriture non annulée est autorisée par recette originale. Une contre-écriture ne peut pas elle-même être contrepassée dans cette version.

Catégories proposées, à adapter localement : première quête, construction, chapelle, quête de semaine, adoration, obsèques, dîmes et autres recettes. Les catégories personnalisées sont possibles. Une catégorie utilisée dans des recettes validées ne peut plus être renommée ; créer une autre catégorie si nécessaire. L’abréviation « Const. » des documents n’est pas importée ou interprétée automatiquement.

## Droits et séparation des fonctions

Les permissions sont distinctes des paiements et reversements :

| Compte | Lire | Saisir/soumettre | Valider | Clôturer |
| --- | --- | --- | --- | --- |
| Secrétaire | Oui | Oui | Non | Non |
| Comptable local | Oui | Non | Oui | Oui |
| Curé | Oui | Non | Oui | Oui |
| Administrateur paroissial | Oui | Oui | Oui | Oui |
| Super administrateur / comptable plateforme | Oui, dans leur périmètre autorisé | Non | Non | Non |

Un compte disposant de toutes les permissions ne peut pas valider son propre travail : le valideur doit différer du créateur, du dernier préparateur et de la personne ayant soumis le comptage. Il n’existe pas de dérogation plateforme à ce contrôle.

Les permissions effectives viennent du backend (`collection:read`, `collection:write`, `collection:validate`, `collection:close`) ; l’accès à la paroisse est contrôlé indépendamment. La nouvelle rubrique nécessite une session dont les permissions ont été actualisées.

## Rapports et exports

Le rapport mensuel et les rapports annuels/personnalisés sont calculés côté serveur, uniquement sur les comptages **VALIDATED**. Ventilation par mois, catégorie, heure et lieu. Les comptages en brouillon et soumis sont comptés séparément et exclus des montants. Les contre-écritures validées réduisent le total de leur période de comptabilisation.

La période personnalisée permet de reproduire une année pastorale de septembre à août sans imposer ces bornes à toutes les paroisses. La période maximale est de 366 jours. Export CSV UTF-8 avec neutralisation des formules de tableur dans les cellules textuelles ; les montants restent des entiers signés, y compris les contre-écritures.

La monnaie prise en charge est XOF. Les montants JSON décimaux, même `1.0`, et les chaînes telles que `"100"` sont refusés pour éviter une conversion ou un arrondi silencieux. Maximum d’un comptage : 1 000 000 000 000 F CFA. Jusqu’à 100 lignes par comptage. Les rapports refusent un volume supérieur à 10 000 lignes agrégées, au lieu de retourner un total tronqué.

## Desktop

Nouvelle rubrique **Quêtes et recettes du mois**, accessible avec `collection:read` dans les paramètres paroissiaux. Elle présente date, état, montant calculé et détail des lignes. Le cache dépend du compte, de la paroisse et du mois ; les montants inconnus restent inconnus. Les motifs de contrôle et identifiants des opérateurs ne sont pas copiés dans cette projection locale.

Lecture seule : saisie, validation, contre-écritures, clôture et export des rapports restent sur le web. Actualisation lorsque la rubrique est active et connectée ; consultation du dernier mois chargé hors connexion. Le desktop charge les pages sans troncature silencieuse, jusqu’à 1 000 comptages, puis oriente vers le registre web paginé.

## Intégrité et architecture

Migration **V46**, quatre tables dédiées : catégories, comptages, lignes et clôtures. Aucun crédit n’est ajouté aux comptes de reversement ; aucune facture SasPay n’est créée. Les écritures comptables existantes des paiements en ligne restent indépendantes.

- RLS sur les quatre tables ; clés étrangères composites pour les liens de paroisse, catégorie et événement liturgique.
- Numéro de version contre l’écrasement concurrent d’un brouillon.
- UUID d’opération et empreinte du contenu initial pour les créations : une répétition identique du même opérateur retourne le même comptage ; une réutilisation avec un contenu différent est refusée. Ce mécanisme ne constitue pas une synchronisation financière hors connexion.
- Verrou transactionnel par paroisse, partagé avec les déclencheurs de protection : soumission, clôture et contre-écriture sont sérialisées.
- Les lignes de comptages soumis/validés et les comptages finalisés sont protégés contre les changements SQL directs. Les mois clôturés ne peuvent recevoir de nouvelles écritures ni être modifiés. Les contre-écritures soumises sont vérifiées par rapport aux lignes de l’original.
- Audit applicatif existant et déclencheurs SQL dédiés. Les changements enregistrés incluent montants, catégories, dates, états, versions et identifiants, sans copier les titres, lieux libres ou motifs dans le JSON d’audit SQL.
- Lectures cohérentes en transaction ; pagination des comptages et chargement groupé des lignes pour la page courante ; agrégations SQL des rapports.

Le code appartient au noyau `business.service.collections`, sans accès interdit aux autres modules Spring Modulith. Le rôle runtime de production établi `missanye_runtime` reçoit explicitement les privilèges nécessaires si ce rôle existe ; les autres environnements doivent provisionner leurs privilèges selon leur identité runtime.

## Vérifications

- Suite backend sur PostgreSQL 17 neuf avec les **46 migrations : 160 tests, zéro échec/erreur, aucun test ignoré**.
- Trois tests de contrat JSON supplémentaires : rejet des montants décimaux/chaînes, distinction null/zéro et contrôle du total physique.
- Desktop : **108 tests**, aucun échec ni erreur, dont quatre tests ignorés selon leurs conditions existantes.
- Frontend : lint et build ; navigateur avec API simulée, couvrant saisie, concordance des totaux, soumission, refus de l’auto-validation, validation par une autre personne, export CSV et affichage mobile à 390 px sans débordement horizontal.
- Cas backend : double envoi d’opération, contenu divergent, version obsolète, permissions, accès interparoisse, RLS sans contexte, montants manquants, écarts, montants nuls, dates futures, protection SQL après validation, clôture avec comptages en attente, conservation d’un mois clôturé après correction et absence de mutation du journal des reversements en ligne.

Les essais navigateur utilisent des réponses simulées ; ils ne remplacent pas une recette avec comptes réels sur l’environnement déployé.

## Limites avant activation

Le rapprochement du document Word avec ses montants réels nécessite toujours une validation humaine. Les écarts repérés ne sont ni corrigés automatiquement ni injectés en comptabilité. Aucun import Word, justificatif joint, signature électronique, envoi de notification ou modification financière offline n’est livré ici.

Avant activation en production, confirmer localement les personnes qui préparent et contrôlent les comptages, les catégories et la signification des totaux physiques. La double validation et la clôture ne sont pas contournables pour pallier un compte manquant : configurer deux personnes distinctes dans le circuit prévu.

## Évolution desktop préparée en 0.2.7

La consultation seule décrite pour 0.2.6 est étendue par les [lots 3 et 4](VIE_PASTORALE_ET_REPRISE_LOTS_3_4.md) : préparation des comptages ordinaires en brouillon dans un mois ouvert, journal chiffré, versions et rapprochement manuel des refus. Contrôle, contre-écritures et clôture restent en ligne.
