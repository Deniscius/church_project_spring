# Renforcement après audit du 1 décembre 2026

État de la première phase. Les compléments locaux RLS et audit sont décrits dans [la seconde phase](2026-12-01-completion.md).

Branche locale : `harden/tenant-audit-indexes`, base `cf9cfc5`. Ces changements ne sont ni poussés ni déployés. Le rapport initial reste le constat de la production avant correctifs.

## Changements préparés

- **V38** protège `administrative_audit_event` contre UPDATE, DELETE et TRUNCATE avec un trigger SQL `ENABLE ALWAYS`. INSERT et SELECT restent permis. Le repository Java expose uniquement l’enregistrement et la lecture récente. La méthode d’enregistrement participe explicitement à la transaction métier : une panne de journalisation remonte et une transaction annulée ne laisse pas un événement de réussite.
- **Traçabilité** ajoutée à la création, modification administrative et suppression d’utilisateurs, au changement volontaire de mot de passe, aux attributions/révocations d’accès par les deux services concernés, aux décisions de reversement et aux annulations de demandes, manuelles ou automatiques. Les changements de rôle, de périmètre global et d’activation des utilisateurs conservent les valeurs avant/après. Aucun mot de passe, RIB, référence bancaire ou contact client n’est ajouté aux détails de ces nouveaux événements. Les libellés français sont disponibles dans le journal web.
- **Cache d’authentification** : les mutations directes d’accès paroissial invalident désormais le cache local, comme les mutations d’utilisateurs. Le TTL existant reste pertinent pour les autres instances ; ce changement ne crée pas une invalidation distribuée.
- **Isolation des dates** : même un acteur global ne peut plus transférer une date de demande vers une autre paroisse. Lors d’un transfert entre demandes de la même paroisse, la validation utilise l’horaire de destination et les champs d’horaire sont réinitialisés sur cette destination, plutôt que de conserver un ancien créneau.
- **V39** ajoute deux index partiels pour les lignes actives : reversements `(paroisse_id, created_at DESC)` et écritures comptables `(reference_externe)`. Le second est volontairement non unique ; l’historique comptable reste compatible avec plusieurs écritures partageant une référence.

## Mesure des index

Essai isolé PostgreSQL 17.12, 200 000 lignes synthétiques par table, 1 000 paroisses simulées ; mêmes projections et prédicats que les recherches ciblées. Tables temporaires clonées avec les index existants avant V39, puis ajout des deux candidats et nouvelle analyse statistique.

| Requête | Avant | Après | Plan après |
|---|---:|---:|---|
| Reversements actifs d’une paroisse, tri chronologique, 200 résultats | 19,935 ms | 0,729 ms | Bitmap Index Scan puis tri |
| Présence d’une référence comptable active, limite 1 | 21,725 ms | 0,028 ms | Index Scan |

Les [plans complets](2026-12-01-accounting-index-plans.txt) conservent les buffers et les temps. Il s’agit d’une mesure ponctuelle sur données synthétiques et tables temporaires : elle justifie le choix des index pour ces recherches, sans prédire les temps de production, le débit global ou le coût des écritures. Aucun test de charge n’a été lancé sur la production.

## Validation et mise en service

Validation finale avec Java 17 et une base PostgreSQL 17.12 vierge dédiée à cet essai : **116 tests backend réussis, aucun échec, aucune erreur, aucun test ignoré**, dont 11 tests de démarrage/parcours HTTP. Les 39 migrations Flyway sont appliquées ; le trigger du journal est activé en mode ALWAYS et les deux nouveaux index sont présents. Les 7 tests Python du diagnostic SasPay passent également. Le frontend passe `npm run lint` et `npm run build`.

Un essai antérieur sur une base de test réutilisée échouait parce que le test de recherche par téléphone attendait une seule demande et trouvait les données de deux exécutions. Le passage final sur base vierge résout cet effet de fixture sans modifier l’assertion ni masquer un test.

Les tests ajoutés couvrent le refus SQL des trois mutations du journal, le rollback d’un événement, la journalisation d’un accès réussi, l’absence d’événement de réussite après un refus, la propagation d’une panne d’audit et le contrôle du transfert des dates. Les tests HTTP existants d’isolation et de synchronisation desktop font partie de la suite backend avec PostgreSQL.

Avant déploiement, vérifier Flyway sur une copie isolée, puis appliquer V38/V39 avec le rôle de migration habituel. Les créations d’index de V39 sont transactionnelles et peuvent attendre/bloquer des écritures sur les tables concernées ; pour des tables devenues volumineuses, prévoir une fenêtre ou adapter la migration à une création concurrente hors transaction avant sa première application. Ne pas modifier une migration déjà appliquée.

Le journal est un historique protégé contre les écritures ordinaires, pas une garantie contre le propriétaire PostgreSQL : celui-ci peut supprimer/désactiver un trigger. Séparer le rôle d’exécution du propriétaire/migrateur, lui retirer UPDATE/DELETE/TRUNCATE sur le journal et conserver ses droits INSERT/SELECT ainsi que l’usage de la séquence. Ne pas renommer les rôles ni changer leurs privilèges automatiquement sans identifier les rôles effectifs du déploiement. L’export protégé, la durée de conservation et la surveillance restent à définir selon les exigences métier.

## Limites conservées explicitement

- Pas d’activation RLS improvisée : l’isolation repose toujours sur les contrôles applicatifs existants. Une défense PostgreSQL par tenant nécessite une conception des rôles, du pool, des traitements globaux et de leurs tests.
- Les nouvelles traces étendent les actions sensibles couvertes ; elles ne constituent pas un audit exhaustif de chaque champ et de chaque paiement. La consultation reste limitée aux 200 événements récents et réservée aux administrateurs globaux autorisés. Les tentatives refusées n’ont pas encore de journal durable distinct de la transaction annulée.
- Aucun changement de protocole desktop ou de facturation, aucun effacement d’historique et aucune configuration de production modifiée.
