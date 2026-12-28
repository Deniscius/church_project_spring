# Architecture Spring Modulith

Le backend utilise Spring Modulith 1.4.14, compatible avec Spring Boot 3.5.3 et Java 17. Il reste un seul processus et un seul déploiement. Cette première étape isole les services transversaux ; les domaines métier ne sont pas encore séparés entre eux.

## Modules et dépendances autorisées

| Module | Responsabilité | Dépendances |
| --- | --- | --- |
| `business` | Demandes, identité, paroisses, paiements, abonnements, synchronisation desktop et API HTTP | `audit`, `notifications`, `documents`, `shared` |
| `audit` | Journal administratif et contrat d’identité de l’acteur | `shared` |
| `notifications` | Envoi des courriels, file durable chiffrée et traitement différé | `shared` |
| `documents` | Stockage des fichiers et optimisation des images | `shared` |
| `monitoring` | Suivi technique : incidents, mesures, arrêts et état des services | `shared` |
| `shared` | Contexte transactionnel de paroisse/plateforme, erreur métier et pagination | Aucune |

Chaque module correspond à un sous-paquet direct de `com.eyram.dev.church_project_spring`. Son `package-info.java` déclare explicitement les dépendances autorisées. Tous sont fermés : seuls les types du paquet racine du module constituent son interface publique ; ses sous-paquets sont internes.

Les consommateurs utilisent notamment `AdministrativeAuditService`, `SecurityAuditRecorder`, `AppMailService` et `StoredFileService`. Le dépôt d’audit et la file de courriels sont internes. L’audit dépend du contrat `AuditPrincipal`, implémenté par l’identité du module métier, plutôt que de l’implémentation Spring Security. `BusinessBootstrap` expose uniquement la préparation du démarrage.

## Compatibilité et limites

Les routes HTTP, formats JSON, migrations SQL et protocole desktop restent inchangés. L’ordre des aspects de contexte, de transaction et du filtre Hibernate est conservé. Les entités déplacées conservent leurs tables existantes.

L’audit conserve son écriture transactionnelle et les courriels leur outbox existante, avec la même dérivation de clé et le même format de chiffrement. Cette intégration n’ajoute pas de registre d’événements Modulith et ne remplace pas ces mécanismes de fiabilité. Les paramètres du stockage et l’ordonnanceur des courriels appartiennent désormais à leurs modules respectifs.

Le module `business` reste large. Une prochaine étape pourra séparer identité, demandes et facturation en remplaçant leurs dépendances croisées par des interfaces ou des événements. Spring Modulith n’apporte, à lui seul, ni équilibrage de charge ni gain de latence garanti.

## Vérification

Depuis la racine du dépôt :

```sh
./Backend/mvnw -f Backend/pom.xml -Dtest=ModulithArchitectureTest test
```

Ce test vérifie l’absence de cycles, les dépendances déclarées, l’interdiction d’accéder aux types internes et l’appartenance de tous les types de production aux six modules fermés. Il génère aussi la documentation du graphe réel dans `Backend/target/spring-modulith-docs/`.

`AuditModuleIntegrationTest` utilise `@ApplicationModuleTest` pour démarrer uniquement l’audit et ses dépendances, vérifier l’absence des services métier et de messagerie, puis écrire et relire un événement sur PostgreSQL. Comme les autres tests d’intégration du dépôt, il nécessite `CI_POSTGRES_SMOKE=true` et une base de test isolée configurée par les variables Spring habituelles. Ne jamais pointer ces tests vers la production.

La commande Maven habituelle `test` inclut automatiquement les tests d’architecture. Les tests PostgreSQL restent conditionnés à leur variable d’activation. Pour ajouter un module, déclarer son interface et ses dépendances, mettre à jour la liste explicite des modules attendus dans le test, puis exécuter la suite complète. Éviter les modules ouverts ou les exclusions qui masqueraient une violation.
