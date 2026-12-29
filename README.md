# Missanye

Missanye permet aux fidèles de demander une messe en ligne, et aux paroisses de gérer les demandes, les paiements, les quêtes et leur équipe.

**Vous voulez utiliser Missanye ?** Lisez le [guide d’utilisation](docs/guide/README.md) : une partie par personne, avec des images.

## Ce que fait Missanye

| Pour | L’essentiel |
| --- | --- |
| Les fidèles | Demander une messe en deux étapes, sans compte. Payer en ligne, frais compris dans le total affiché. Retrouver la demande et le reçu. |
| Le secrétariat | Enregistrer et encaisser une demande sur une page. Imprimer les reçus et les intentions. Compter les quêtes. |
| Le curé | Accepter ou refuser les messes spéciales. Préparer les équipes. Contrôler les quêtes. |
| Le comptable | Suivre l’argent en ligne et les espèces. Demander un virement. Contrôler les quêtes et clôturer le mois. |
| L’administrateur | Régler les horaires, les tarifs, le reçu, les quêtes, l’équipe et le compte bancaire. |
| L’équipe Missanye | Accueillir les paroisses, suivre les abonnements, les virements, les gains et les pannes. |

## Règles à connaître

- L’administrateur indique le compte bancaire, le comptable de la paroisse demande le virement. La paroisse est prévenue par e-mail.
- L’historique de la paroisse montre qui a fait quoi, et quand. Personne ne peut le modifier.
- Un fidèle n’a pas de compte. Son code de suivi suffit ; perdu, il lui est renvoyé par e-mail.
- Les espèces se reçoivent seulement à la paroisse : le secrétariat enregistre la demande et encaisse.
- Une messe spéciale attend la réponse de la paroisse avant tout paiement. Les autres demandes sont acceptées d’office.
- Par défaut, une demande se fait au moins 24 heures avant la messe. Impayée, elle est annulée 6 heures avant.
- La plateforme reçoit 150 F CFA par demande payée en ligne, en plus de l’offrande. Rien n’est pris sur les espèces.
- Une personne a une seule paroisse active. Un départ ou une nomination coupe aussitôt l’ancien accès.
- Une adresse e-mail de compte ou de paroisse est enregistrée après la saisie d’un code reçu à cette adresse.
- On ne valide pas une quête que l’on a comptée soi-même.

## Organisation du dépôt

| Dossier | Contenu |
| --- | --- |
| `Backend/` | Serveur : Java 17, Spring Boot 3.5, PostgreSQL, Flyway |
| `Frontend/church-frontend/` | Site : React 19, Vite |
| `Desktop/` | Application Windows : JavaFX 17, utilisable sans Internet |
| `docs/` | Documentation |
| `k6/`, `performance/` | Essais de charge |

Le site et l’application Windows parlent au même serveur. Lui seul accède à la base de données.

## Lancer en local

Il faut Java 17, Node.js 22 et PostgreSQL 16.

1. Créer la base :

```bash
createdb church_project_db
```

2. Copier la configuration, puis remplir `Backend/.env`. `JWT_SECRET` et le mot de passe de la base sont obligatoires. `APP_ADMIN_SEED_PASSWORD` est celui du premier compte, `admin`.

```bash
cp Backend/.env.example Backend/.env
```

3. Lancer le serveur, sur le port 8081. Il crée les tables tout seul.

```bash
cd Backend && set -a && . ./.env && set +a && ./mvnw spring-boot:run
```

4. Dans un autre terminal, lancer le site, puis ouvrir `http://localhost:5173` :

```bash
cd Frontend/church-frontend && cp .env.example .env && npm ci && npm run dev
```

5. Au besoin, lancer l’application de bureau :

```bash
cd Desktop && mvn javafx:run -Ddesktop.api.url=http://localhost:8081
```

## Vérifier

```bash
cd Backend && ./mvnw verify
```

```bash
cd Desktop && mvn verify
```

```bash
cd Frontend/church-frontend && npm run lint && npm run build
```

GitHub relance ces contrôles à chaque proposition de changement. Les tests du serveur qui demandent PostgreSQL y utilisent une base jetable.

## Mettre en ligne

Le serveur est prévu pour [Render](docs/RENDER.md), la base pour Neon ou Render, le site pour Vercel ou Render. Les migrations s’exécutent au démarrage du serveur.

Les secrets se règlent sur l’hébergeur, jamais dans le dépôt. Sans service d’e-mails (SMTP), ni les codes, ni les liens de mot de passe, ni les rappels ne partent. Pour les paiements, voir [SasPay](docs/SASPAY.md).

## Documentation

| Sujet | Document |
| --- | --- |
| Utiliser Missanye | [Guide d’utilisation](docs/guide/README.md) |
| Rôles, paroisses, nominations | [ROLES_TENANTS](docs/ROLES_TENANTS.md) |
| Écrans, vocabulaire, parcours | [Référentiel d’interface](docs/ux/README.md) |
| Paiement en ligne | [SasPay](docs/SASPAY.md), [tests](docs/SASPAY_TESTS.md) |
| Trouver la cause d’une panne | [Suivi technique](docs/SUIVI_TECHNIQUE.md) |
| Sauvegarder ou restaurer la base | [Sauvegarde et restauration](docs/operations/sauvegarde-et-restauration.md) |
| Application Windows | [Présentation](Desktop/README.md), [par paroisse](docs/DESKTOP_PAROISSE.md), [sans Internet](docs/DESKTOP_HORS_CONNEXION.md), [comparaison avec le site](docs/DESKTOP_PARITE_WEB.md) |
| Organisation du serveur | [Modules](docs/SPRING_MODULITH.md), [montée en charge](docs/SCALING.md) |

## Auteur

Missanye est un projet de **Dénis ADJEVI** (ADJEVI Koffi Eyram Dénis), qui en assure la conception, le développement et le suivi.

Ont aussi contribué au code : Kossi KOFFI, Devmodjo et othniel.aghey.
