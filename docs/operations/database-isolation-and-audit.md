# Isolation PostgreSQL et exploitation du journal

## Deux identités obligatoires en production

Le backend utilise un **compte d’exécution** distinct du **propriétaire/migrateur**. Un propriétaire, un SUPERUSER ou un compte BYPASSRLS contourne normalement les politiques PostgreSQL : l’application refuse donc de démarrer en production avec cette identité. Le contrôle porte sur `current_user` et `session_user`, ainsi que leur appartenance aux rôles propriétaires. Il est également vérifié par le contrôle de santé du journal.

À préparer sur une copie isolée avant tout déploiement :

1. Créer un login applicatif dédié, sans SUPERUSER, BYPASSRLS, CREATEROLE, CREATEDB, REPLICATION ni appartenance aux propriétaires. Ne pas réutiliser le propriétaire en faisant simplement `SET ROLE` dans le pool.
2. Garder le propriétaire pour Flyway. Les deux mots de passe restent dans le gestionnaire de secrets de l’hébergeur.
3. Appliquer les migrations puis exécuter, avec le propriétaire :

   ```sh
   psql "$MIGRATION_DATABASE_URL" \
     -v runtime_role=missanye_runtime \
     -v migration_role=neondb_owner \
     -f Backend/scripts/configure_runtime_role.sql
   ```

   Adapter **les noms des deux rôles existants**. Le script est transactionnel ; il attribue les droits métier et les séquences, puis retire les droits sur l’historique Flyway et la modification/suppression du journal. Il n’accorde pas automatiquement des droits généraux aux futures tables. Vérifier aussi que CREATE sur le schéma n’est pas hérité de PUBLIC ou d’un autre rôle.
4. Configurer le backend :

   | Variable | Identité |
   |---|---|
   | `SPRING_DATASOURCE_URL` | Base PostgreSQL de l’application |
   | `SPRING_DATASOURCE_USERNAME` | Login applicatif dédié |
   | `SPRING_DATASOURCE_PASSWORD` | Secret du login applicatif |
   | `FLYWAY_USER` | Propriétaire/migrateur |
   | `FLYWAY_PASSWORD` | Secret du migrateur |
   | `SPRING_PROFILES_ACTIVE` | `prod` |

   Ces variables sont uniquement côté backend. Les identifiants Flyway sont facultatifs en développement mais doivent être distincts en production. Le propriétaire doit pouvoir créer les fonctions, contraintes, politiques et triggers ; le compte d’exécution ne doit pas pouvoir le faire.
5. Vérifier les migrations, la disponibilité, la connexion globale et locale, une demande publique, un paiement simulé avec callback signé, le reçu et la synchronisation desktop. Ne pas revenir à un ancien binaire qui n’initialise pas le contexte RLS avec le nouveau compte d’exécution.

Aucun de ces changements d’identités ou de privilèges n’est appliqué automatiquement à la production par ce travail.

## Périmètre de la RLS

V41 active les politiques sur **22 tables** : demandes et dates, factures, détails de paiement, comptes et écritures comptables, reversements, abonnements, chorales et invitations, journal administratif, corrélations SasPay, journal et horloges de synchronisation desktop, ainsi que les catalogues et leurs jours autorisés.

- Pour les données privées, une transaction sans contexte n’a aucun accès avec le rôle applicatif.
- Les catalogues restent lisibles pour les parcours publics ; leurs écritures sont restreintes à la paroisse courante.
- L’annuaire public et le plan d’identité (`users`, `paroisse_access`) gardent leurs contrôles applicatifs : ils servent notamment à découvrir les accès avant de résoudre la paroisse. Ils ne doivent pas être présentés comme isolés par RLS. Leurs changements sensibles sont audités en base.
- Le rôle applicatif peut lire ses événements d’audit lorsque leur acteur correspond au contexte courant, ce qui permet notamment INSERT RETURNING. L’API de consultation/export du journal complet reste réservée à la permission globale `administrative-audit:read`.
- Les traitements globaux et les parcours publics à capacité — code de suivi, invitation, paiement, callback signé — ont un périmètre global explicitement ouvert dans du code de confiance. Aucun paramètre HTTP ne choisit ce périmètre. La signature du webhook est vérifiée avant son ouverture.

Le dialecte JPA fixe les paramètres PostgreSQL avec `set_config(..., true)` sur **la connexion de la transaction**. Ils disparaissent au commit/rollback, y compris avec le pool. Les transactions REQUIRES_NEW ont leur propre contexte. L’ordre des intercepteurs est : périmètre autorisé, transaction, filtre Hibernate. Les appels JDBC sur des tables protégées doivent participer à ces transactions ; une simple annotation sans transaction ne définit pas de paramètres sur une connexion JDBC empruntée indépendamment.

Les contraintes composites V40 empêchent les associations demande/type/tarif/horaire et date/horaire entre paroisses. Les colonnes de rattachement dérivées sont alimentées en base, sans changement du protocole desktop.

Cette architecture protège notamment contre les requêtes applicatives oubliant un filtre. **Elle ne résiste pas à une compromission complète du compte SQL partagé capable de changer les paramètres de session**, ni à un administrateur propriétaire. Les contrôles Spring, la validation des entrées, les requêtes paramétrées et la séparation des rôles restent indispensables.

## Révocation et cache

V43 incrémente une version de sécurité lors des changements de mot de passe, identifiant, rôle, statut et accès paroissiaux. PostgreSQL sérialise ces incréments, même pour une écriture SQL directe. La version ne peut pas être diminuée par une mise à jour ordinaire.

Chaque requête authentifiée effectue une lecture indexée et non mise en cache de cette version. Un ancien jeton est refusé dès la requête suivante, même sur une autre instance qui aurait encore des permissions en cache. La connexion invalide le cache de l’identifiant utilisé avant de vérifier les identifiants. Les flux SSE ferment les abonnements révoqués au contrôle suivant. Cela n’interrompt pas rétroactivement une requête déjà en cours.

## Contenu et protection du journal

- V38 interdit UPDATE, DELETE et TRUNCATE sur le journal ; le compte d’exécution n’a pas les droits de modification/suppression. Le propriétaire conserve ses capacités administratives : ce n’est pas un stockage inviolable face au propriétaire.
- Les événements métier décrivent les décisions ; V44 complète cette couverture avec **17 triggers** sur les tables métier sensibles. Les données `changes` contiennent les valeurs avant/après selon une liste explicite de champs autorisés. Les détails JSON ne sont pas tronqués.
- Aucun mot de passe, hash, code de suivi, lien de paiement, token d’invitation, texte d’intention, contact client ou RIB n’est copié dans ces changements. Une modification de mot de passe est signalée par un booléen, sans sa valeur. L’identité de l’acteur reste une donnée du journal et doit être protégée.
- Les changements non sensibles, par exemple un timestamp seul, ne génèrent pas un nouvel événement de base. Les événements métier et SQL peuvent décrire deux niveaux d’une même opération ; le `requestId` permet de les rapprocher.
- Les événements de réussite participent à la transaction métier. Les réponses HTTP 401/403 sont enregistrées dans une transaction indépendante ; un rollback métier ne les efface pas. Une réponse 404 n’est pas automatiquement qualifiée de refus d’autorisation.
- Les refus enregistrent la méthode et le **modèle de route**, jamais l’URL brute, les paramètres ou le corps. Le serveur génère le `X-Request-ID` ; il ne fait pas confiance à une valeur fournie par le client.

La consultation web est paginée, avec filtres d’action, résultat et dates. L’API accepte également paroisse et acteur. L’ancien endpoint des événements récents reste compatible. L’export CSV est protégé par les mêmes droits, non mis en cache et neutralise les formules de tableur. Il fournit 1 000 lignes au maximum par appel et annonce les pages restantes et la date de coupure dans ses en-têtes. La recherche est limitée à 100 lignes par page.

## Conservation et archivage

**Politique par défaut : conserver tous les événements, sans purge automatique.** Aucune durée légale n’a été inventée. Toute future purge nécessite une politique métier approuvée, un archivage vérifié et une procédure de maintenance séparée du rôle applicatif.

L’outil `Backend/scripts/archive_audit.py` télécharge les pages de l’API et écrit un dossier privé (0700), des fichiers privés (0600) et un manifeste HMAC-SHA256. Il refuse les redirections, ne remplace pas un fichier existant et ne suit pas les liens symboliques des fichiers d’archive.

```sh
# Fournir ces variables via le gestionnaire de secrets, sans les afficher :
# AUDIT_API_TOKEN : jeton court d'un administrateur global autorisé
# AUDIT_ARCHIVE_KEY : clé aléatoire d'au moins 32 octets, encodée en base64
python3 Backend/scripts/archive_audit.py \
  --base-url https://api.votre-domaine.tld \
  --output /chemin/prive/archive-audit-nouvelle

python3 Backend/scripts/archive_audit.py --verify /chemin/prive/archive-audit-nouvelle
```

La clé de signature doit être conservée **hors du dossier archivé**. Un détenteur de cette clé peut produire une nouvelle signature : le HMAC n’est pas une garantie WORM. Copier les archives vérifiées vers un stockage chiffré sous des droits distincts et, si requis, avec rétention immuable. Aucune destination externe ni tâche de transfert n’a été configurée sans connaître les comptes et la politique de stockage.

L’export paginé conserve une date de coupure mais n’est pas un snapshot PostgreSQL : des transactions concurrentes peuvent terminer pendant le téléchargement. Pour une sauvegarde cohérente et une restauration complète, conserver aussi les sauvegardes PostgreSQL du fournisseur. L’archive ne supprime jamais les événements sources ; une erreur ou une limite atteinte laisse un dossier incomplet sans manifeste signé.

## Surveillance

- `auditIntegrity` surveille la protection du journal, les politiques RLS, les triggers et les privilèges attendus. En production, ce contrôle et la base participent à `/actuator/health/readiness`. Un contrôle de disponibilité doit surveiller ce endpoint.
- Une impossibilité de conserver un refus laisse la réponse refusée, produit un log d’erreur limité au `requestId` et au type d’erreur et incrémente `audit_write_failures_total`.
- Prévoir une alerte Prometheus sur `increase(audit_write_failures_total[5m]) > 0`, ainsi qu’une alerte sur l’indisponibilité du backend et une hausse durable des HTTP 5xx. L’exposition Prometheus existante exige l’authentification appropriée : ne pas rendre les métriques privées publiques pour simplifier la collecte.

Aucune notification externe n’a été envoyée ni aucun système de supervision tiers configuré par ces changements.
