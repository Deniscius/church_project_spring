# Complément : isolation en base, couverture et exploitation de l’audit

Cette phase complète les correctifs locaux précédents sur `harden/tenant-audit-indexes` (base master `cf9cfc5`). La production et le dépôt distant restent inchangés.

## Résultat préparé

| Chantier | Réalisation |
|---|---|
| Associations entre paroisses | Contraintes composites et colonnes de rattachement dérivées dans V40 |
| RLS PostgreSQL | Politiques sur 22 tables, contexte sur la connexion transactionnelle, absence de contexte refusée pour le rôle non propriétaire |
| Identités SQL | Compte applicatif distinct du migrateur, script de privilèges transactionnel, refus du démarrage avec une identité pouvant contourner la séparation |
| Cache d’authentification | Version de sécurité maintenue en base et vérifiée à chaque requête, rafraîchissement du cache à la connexion, révocation des flux SSE |
| Audit métier | Événements de demandes, utilisateurs, droits, caisse, paiements et reversements, complétés par les modifications sensibles de 17 tables en SQL |
| Refus et corrélation | 401/403 durables dans une transaction indépendante, identifiant généré côté serveur et modèles de routes sans secrets |
| Consultation | Pagination serveur, filtres, affichage des changements avant/après, export CSV protégé et borné |
| Archivage | Utilitaire d’export signé et vérification, fichiers privés, aucun effacement de la source |
| Exploitation | Indicateur de santé et disponibilité conditionnée à l’intégrité en production, compteur d’échec d’audit, procédure de déploiement et conservation sans purge |

Les points exigeant des identités réelles ou une décision de stockage sont documentés dans [la procédure d’exploitation](../operations/database-isolation-and-audit.md). Le rôle et les secrets de production ne sont pas remplacés automatiquement. Les archives ne sont pas envoyées vers un service externe inconnu.

## Vérifications

Validation cumulée : **135 tests backend réussis, aucune erreur, aucun échec, aucun test ignoré** ; **12 tests Python réussis** ; lint et build frontend réussis. La suite complète de 134 tests a été suivie d’une relance ciblée des parcours HTTP et filtres après l’ajout du cas de refus CSRF (135 tests dans les rapports finaux). Les 44 migrations sont appliquées et validées sur PostgreSQL 17.12 isolé. Java 17 a servi aux tests et à la compilation.

Le contrôle de disponibilité a été vérifié avec le login SQL restreint : HTTP 200, puis HTTP 503 après désactivation contrôlée d’un trigger requis dans la base de test, et retour à HTTP 200 après restauration. Un administrateur global consulte et exporte le journal ; une session paroissiale distincte reçoit HTTP 403 sur ces deux opérations.

Tests natifs PostgreSQL avec un rôle non propriétaire : lectures et écritures entre paroisses bloquées, contexte absent refusé, absence de contamination du pool, restauration après REQUIRES_NEW, impossibilité de modifier/supprimer le journal ou de désactiver ses triggers. Des tests vérifient aussi les contraintes entre paroisses, l’écriture du journal par un utilisateur local et l’absence de secrets dans les changements SQL.

La suite HTTP utilise une limite de connexion adaptée aux nombreux scénarios exécutés depuis une seule IP ; les seuils de production restent inchangés.

Les parcours HTTP existants s’exécutent avec un rôle SQL restreint à l’intérieur des transactions de requête : demandes publiques, accès locaux/globaux, IDOR, cache, reçus, paiements simulés, callbacks signés et synchronisation desktop. Les nouvelles vérifications couvrent la révocation immédiate, les refus durables après rollback, la pagination et l’export protégé. Les fixtures de test utilisent leur propriétaire SQL, dans des bases PostgreSQL isolées `church_*`.

Le démarrage avec le propriétaire comme identité applicative a été refusé comme prévu (code de sortie 1). Le catalogue final de la base isolée confirme 44 migrations appliquées, 22 tables sous RLS, 17 triggers de mutation métier et aucun index invalide.

Un démarrage séparé a également été réalisé avec un véritable login non propriétaire, des identifiants Flyway distincts et le garde-fou de rôle activé. La disponibilité, le refus d’une requête anonyme, la connexion, `/auth/me`, la recherche d’audit et l’export CSV ont répondu correctement.

Les tests Python vérifient la signature d’archive, les modifications de fichiers, la mauvaise clé et le refus des chemins de traversée et des remplacements. La CI découvre désormais ces tests avec les diagnostics de paiement.

## Limites à conserver dans la revue

La RLS n’est pas appliquée au plan d’identité ni à l’annuaire public ; les catalogues restent publics en lecture. Les contrôles applicatifs restent requis. Le propriétaire et une compromission complète de l’identité SQL partagée ne sont pas neutralisés par les paramètres de contexte RLS. Le HMAC d’archive n’est ni une sauvegarde transactionnelle PostgreSQL ni un stockage WORM. Aucun test de charge en production n’a été lancé.

Le changement de rôles est une condition de mise en service : en profil prod, conserver le propriétaire comme compte applicatif provoquera volontairement un refus du démarrage. Les nouveaux index et contraintes doivent être examinés sur une copie représentative avant le déploiement ; aucun gain global de débit n’est revendiqué sur la seule base des essais synthétiques des deux index de la première phase.
