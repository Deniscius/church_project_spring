# Audit isolation, index et traçabilité — 1 décembre 2026

## Périmètre et conclusion

Revue du backend à la révision `cf9cfc5e0627a88e8e253cbeeac68da42be21209`, correspondant au déploiement Render actif observé. Inspection en lecture seule du catalogue PostgreSQL de la base de production Missanye, branche production Neon. Aucune modification de données, de schéma, de configuration ou de déploiement.

| Principe | État constaté | Limite principale |
|---|---|---|
| Isolation des paroisses | Contrôles applicatifs présents, filtrage Hibernate et requêtes JDBC explicitement restreintes | Aucune politique RLS PostgreSQL ; dépendance au contexte et aux contrôles applicatifs |
| Index | 136 index présents, tous valides ; principaux parcours des demandes et paiements couverts | Quelques recherches sans index adapté ; performances sous charge non établies |
| Journal d’audit | Journal administratif existant et consultation réservée aux administrateurs globaux autorisés | Couverture partielle et absence de protection SQL imposant un historique en ajout seulement |

Les preuves de catalogue et les comptages agrégés figurent dans [2026-12-01-evidence.json](2026-12-01-evidence.json). Ce constat ne constitue ni une certification IDOR ni un test de charge.

## 1. Isolation des données

Les contrôles existent à plusieurs niveaux : résolution du tenant depuis l’utilisateur authentifié, nettoyage du contexte dans `AuthTokenFilter`, contrôle d’appartenance dans `TenantAccessService`, filtre Hibernate activé autour des transactions et clauses de paroisse explicites dans les chemins JDBC examinés, notamment synchronisation desktop et impayés. Le cache des réponses paroissiales inclut l’identité de la paroisse et sa révision. Les accès globaux sont des exceptions fonctionnelles explicitement autorisées.

Sources : `security/jwt/AuthTokenFilter.java`, `security/UserTenantResolver.java`, `security/TenantAccessService.java`, `context/TenantFilterAspect.java`, `service/cache/ParishResponseCache.java` sous `Backend/src/main/java/com/eyram/dev/church_project_spring/`. Le test `ApplicationStartupSmokeTest.assertTenantObjectIsolation` vérifie plusieurs refus entre paroisses, y compris après échauffement du cache. Il ne couvre pas exhaustivement tous les rôles et toutes les mutations.

La base comporte 36 tables publiques et aucune politique RLS ; aucun indicateur RLS n’est actif. Le filtre Hibernate ne protège pas automatiquement les requêtes JDBC, les traitements sans contexte ou toutes les futures méthodes. Aucun contournement exploitable n’a été démontré pendant cet audit.

Quatre contrôles de cohérence en production retournent chacun **zéro incohérence** : paroisse d’une demande comparée à celle de son type, de son tarif, de son horaire et des horaires de ses dates. Les clés étrangères ordinaires ne garantissent toutefois pas à elles seules ces égalités entre paroisses. Ce résultat porte uniquement sur ces quatre relations et les données présentes.

À renforcer : étendre la matrice de tests à chaque rôle et aux lectures, exports, mutations et synchronisations ; imposer les associations du même tenant par des contraintes adaptées lorsque possible. Étudier ensuite une RLS avec rôle applicatif dédié, contexte transactionnel compatible avec le pool et règles explicites pour les traitements globaux. Ne pas activer une RLS générale sans cette conception et ses tests.

Le cache d’authentification a un TTL de cinq secondes. Des mutations d’utilisateur invalident le cache local ; avec plusieurs instances, cette invalidation n’est pas une diffusion globale. Ne pas promettre une révocation instantanée sans vérifier ce scénario.

## 2. Index des tables

Les 136 index sont valides. Les 37 migrations Flyway observées sont appliquées avec succès. Les index des demandes couvrent notamment paroisse, statut, paiement et date de création ; les paiements disposent de contraintes d’unicité et d’index de transaction ; le journal administratif est indexé par date, cible et paroisse.

Deux candidats concrets à mesurer dans un environnement isolé :

- `demande_reversement` : la méthode `DemandeReversementRepository.findByParoisseAndStatusDelFalseOrderByCreatedAtDesc` ne dispose pas d’un index commençant par la paroisse et couvrant ce tri. Évaluer un index partiel sur `(paroisse_id, created_at DESC)` pour les lignes actives.
- `ecriture_comptable` : `EcritureComptableRepository.existsByReferenceExterneAndStatusDelFalse` recherche une référence sans index sur cette colonne. Évaluer un index adapté à cette recherche. **Ne pas rendre la référence seule unique** : plusieurs étapes d’un reversement peuvent partager cette référence.

Le contrôle des clés étrangères repère 17 relations sans index complet non partiel commençant par leurs colonnes. Plusieurs possèdent déjà un index partiel utile aux lectures actives : ce chiffre ne signifie donc pas 17 index à créer. Prioriser les volumes, les jointures et les opérations sur les lignes parentes avant toute décision.

Les tables observées sont petites. Les parcours séquentiels présents dans les statistiques peuvent être le meilleur choix du planificateur ; ils ne démontrent pas un défaut. Aucun index ne doit être supprimé sur la seule base d’un compteur d’utilisation faible. Les prochaines décisions nécessitent des plans `EXPLAIN (ANALYZE, BUFFERS)` et des données représentatives dans une copie isolée, puis une comparaison des lectures, écritures et coûts de stockage.

## 3. Journal des audits

`V29__administrative_audit_log.sql` crée le journal administratif. `AdministrativeAuditService` enregistre six catégories de décisions : acceptation/rejet d’inscription, activation manuelle, prolongation, annulation en attente et résiliation d’abonnement. Les appels examinés participent aux transactions des services métier. Les événements contiennent l’action, la cible, la paroisse éventuelle, l’acteur, la date et un détail limité. La consultation des 200 derniers événements exige la permission `administrative-audit:read` **et** un principal global dans `AdministrativeAuditController`.

La qualification « append-only » est actuellement une intention : les colonnes `updatable=false` de l’entité contraignent l’ORM, pas les écritures SQL. Aucun trigger utilisateur ni politique RLS n’est présent sur la table. Le rôle utilisé pour l’inspection dispose de UPDATE et DELETE ; ses droits ne prouvent pas ceux du rôle réellement utilisé par le backend. Aucun essai de modification n’a été effectué.

La couverture n’est pas un audit transversal : les changements de droits et d’accès, les modifications/suppressions de demandes et les opérations financières ne passent pas tous par ce journal. Des traces existent ailleurs — écritures comptables, identité de l’encaisseur, suppression logique et idempotence desktop — mais elles ne remplacent pas un historique homogène des actions sensibles. L’unique événement actuellement présent ne permet pas de conclure à une perte d’événements.

À réaliser en priorité :

1. Séparer le rôle propriétaire/migration du rôle d’exécution ; interdire à ce dernier la modification et la suppression des événements, avec une protection SQL complémentaire adaptée. Vérifier les droits effectifs, pas seulement les annotations Java.
2. Journaliser les changements de rôles, accès paroissiaux, opérations financières et suppressions sensibles. Conserver acteur, tenant, cible, action, résultat et identifiant de corrélation ; limiter les valeurs avant/après aux champs nécessaires et exclure secrets et données de paiement sensibles.
3. Garder l’événement de réussite dans la transaction métier ; prévoir un canal distinct pour les refus/échecs si nécessaire, car un rollback ne doit pas effacer la seule preuve d’une tentative refusée.
4. Définir une conservation, une consultation filtrée/paginée, un export protégé et une surveillance. Une interdiction SQL ne rend pas le journal inviolable face au propriétaire de la base ; une conservation externe protégée peut être nécessaire selon les exigences.

## Priorités et critères de validation

| Priorité | Chantier | Validation attendue |
|---|---|---|
| P1 | Protection et couverture de l’audit | Le rôle applicatif ne peut ni modifier ni supprimer un événement ; actions sensibles tracées ; tests de réussite, refus et rollback |
| P1 | Régression d’isolation | Matrice de rôles sur lecture, mutation, export, cache et synchronisation ; refus des objets étrangers et des associations entre paroisses |
| P2 | Index ciblés | Plans et mesures avant/après sur volumes représentatifs ; pas de régression des écritures |
| P2 | Défense PostgreSQL par tenant | Conception des contraintes/RLS et rôles, tests de pool, traitements globaux et absence de contexte avant déploiement |

## Limites de vérification

Revue de code et inspection de catalogue/agrégats effectuées ; aucun test d’intrusion, de charge ou de mutation en production. Les tests unitaires ciblés `TenantContextTest`, `TenantAccessServiceTest` et `AdministrativeAuditServiceTest` ont été demandés localement, mais Maven a échoué avant leur exécution : téléchargement du parent Spring Boot impossible (`Network is unreachable`). Aucun succès de test local n’est revendiqué. Aucun correctif produit, commit ou push n’a été réalisé pendant cet audit.
