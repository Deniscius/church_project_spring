# Déploiement Missanye sur Render

Architecture cible :

| Service | Type Render | Rôle |
|---------|-------------|------|
| `missanye-db` | PostgreSQL | Base Flyway / JPA |
| `missanye-api` | Web (Docker) | Spring Boot 3 / Java 17 |
| `missanye-web` | Static Site | React (Vite) |

Région : **Frankfurt (EU Central)** — plus proche du Togo que Oregon.  
Le blueprint IaC est à la racine : [`render.yaml`](../render.yaml).

## Formulaire Dashboard (1 service Docker = API seulement)

Si tu crées **missanye-api** à la main (pas le Blueprint) :

| Champ | Valeur |
|-------|--------|
| Name | `missanye-api` |
| Runtime | `Docker` |
| Branch | `master` |
| Region | `Frankfurt (EU Central)` — sinon Oregon |
| Root Directory | `Backend` |
| Dockerfile Path | `./Dockerfile` |
| Health check | laisser vide : à pleine charge la réponse peut dépasser 5 s, et Render redémarrerait un serveur qui travaille |
| Disk (optionnel) | mount `/app/uploads` |

Ne laisse pas Root Directory vide : le Dockerfile est dans `Backend/`, pas à la racine.

Il reste à créer **Postgres** (`missanye-db`, même région) et le **static site** `missanye-web` (root `Frontend/church-frontend`). Le Blueprint fait les 3 d’un coup.

## Prérequis

1. Compte [Render](https://render.com) + dépôt GitHub/GitLab connecté.
2. Budget : Postgres `basic-256mb` + web `starter` (le free Postgres n’est plus fiable / souvent indisponible). Le static site reste gratuit.
3. Secrets prêts :
   - `JWT_SECRET` — Base64 ≥ 32 octets (`openssl rand -base64 32`)
   - Clé API et secret webhook SasPay (sandbox avant toute activation live)
   - URLs HTTPS des deux services (connues après le 1er deploy)

## Déploiement Blueprint (recommandé)

1. Push de la branche contenant `render.yaml`.
2. Render Dashboard → **New** → **Blueprint** → sélectionner le dépôt.
3. Apply. Les clés `sync: false` restent à renseigner.
4. Noter les URLs :
   - API : `https://missanye-api.onrender.com`
   - Front : `https://missanye-web.onrender.com`
5. Dans **missanye-api** → Environment :

   | Variable | Exemple |
   |----------|---------|
   | `JWT_SECRET` | `(openssl rand -base64 32)` |
   | `APP_CORS_ALLOWED_ORIGINS` | `https://missanye-web.onrender.com` |
   | `SPRING_MAIL_HOST` | `smtp-relay.brevo.com` (défini par le Blueprint) |
   | `SPRING_MAIL_PORT` | `2525` (STARTTLS) : Render gratuit bloque 25, 465 et 587 |
   | `SPRING_MAIL_USERNAME` | identifiant SMTP fourni par Brevo |
   | `SPRING_MAIL_PASSWORD` | **clé SMTP Brevo**, jamais la clé API |
   | `APP_MAIL_FROM` | expéditeur vérifié dans Brevo (ex. `noreply@missanye.com`) |
   | `APP_MAIL_CHECK_DOMAIN` | `true` par défaut : une adresse dont le domaine ne reçoit pas de courrier est refusée ; `false` pour couper ce contrôle |
   | `APP_URL` | `https://missanye-web.onrender.com` |
   | `SASPAY_ENABLED` | `false` tant que le marchand n'est pas configuré |
   | `SASPAY_API_KEY` | secret du backend, jamais une variable `VITE_*` |
   | `SASPAY_WEBHOOK_SECRET` | secret du webhook correspondant à l'environnement |
   | `SASPAY_COUNTRY` | `TG` |
   | `SASPAY_API_BASE_URL` | `auto` : serveur sélectionné selon la clé ; une URL explicite doit correspondre à son environnement |

6. Dans **missanye-web** → Environment (rebuild requis) :

   | Variable | Exemple |
   |----------|---------|
   | `VITE_API_BASE_URL` | `https://missanye-api.onrender.com` |
   | `VITE_PUBLIC_SITE_URL` | `https://missanye-web.onrender.com` |

7. Dans Brevo → **Transactional** → **Settings** → **Configuration**, créer/copier les identifiants SMTP. Vérifier aussi l'expéditeur ou authentifier le domaine `missanye.com` (SPF/DKIM).
8. Redéployer **web** puis **api** (ou Manual Deploy).
9. Envoyer un e-mail transactionnel de test et vérifier son statut dans les journaux Brevo.
10. Tableau de bord SasPay → webhook → `https://missanye-api.onrender.com/webhooks/saspay`. Exécuter la [recette sandbox](SASPAY_TESTS.md) avant le passage en live. Le retour navigateur signé n’est pas une preuve de paiement.

## Comportements importants

### `DATABASE_URL` → JDBC

Render injecte `postgres://…`. Au démarrage, `DatabaseUrlBootstrap` le convertit en `jdbc:postgresql://…?sslmode=require` et renseigne user/password Spring.

### Auth cookie / CSRF

`onrender.com` est un **public suffix** : `missanye-web` et `missanye-api` sont **cross-site**.

- `JWT_COOKIE_SECURE=true`
- `JWT_COOKIE_SAME_SITE=None`
- CORS = URL exacte du front (sans slash final)
- Mutations cookie : header `X-Requested-With: XMLHttpRequest` (envoyé par `apiClient`)

Avec domaines custom sur le même eTLD+1 (`www.missanye.com` + `api.missanye.com`), repasser `JWT_COOKIE_SAME_SITE=Lax`.

Le profil `prod` active aussi `server.forward-headers-strategy=framework` et `app.mail.fail-closed=true` (SMTP obligatoire).

### Aperçu PDF (reçus / feuilles)

L’aperçu utilise **PDF.js** (canvas) : plus d’iframe PDF native (souvent vide sur Render / Safari).

CSP du static site (`missanye-web`) doit autoriser au minimum :
`worker-src 'self' blob:; frame-src 'self' blob: data:; object-src 'self' blob: data:;`

Si le service a été créé **hors Blueprint**, recopier ces directives dans Dashboard → **Headers** (sinon l’ancien CSP reste actif même après un push `render.yaml`).

### Health check

`GET /actuator/health/liveness` répond sans interroger la base : c’est l’adresse à donner au service qui garde le serveur éveillé.

### Stockage fichiers

Les logos et les scans sont enregistrés dans PostgreSQL et recopiés sur le disque à la demande : un redémarrage ne les efface plus. Le disque `/app/uploads` du blueprint est facultatif ; en offre gratuite, retirer le bloc `disk`.

### Cold start (free / starter)

Les instances free s’endorment : premier hit lent. Préférer `starter` pour l’API en démo client.

### Rester dans les offres gratuites (Render + Neon)

Neon gratuit compte le temps où la base est éveillée. Elle s'endort après cinq minutes sans requête.

- Au repos, l'application n'interroge plus la base. Les tâches de fond reprennent à la première visite, et toutes les heures pendant trois minutes (`APP_DATABASE_REST=false` pour revenir au fonctionnement continu).
- Un rappel ou une annulation peut donc partir avec une heure de retard au plus quand personne n'utilise l'application.
- Render donne 750 heures par mois **à tout l'espace de travail**, pas à chaque service. Un service allumé jour et nuit en prend 744 sur un mois de 31 jours : il ne reste rien pour un deuxième.
- Garder un seul service éveillé, et seulement le jour : de 5 h à 22 h, il consomme environ 535 heures. Les autres services gratuits doivent pouvoir dormir.
- Adresse à visiter pour garder le serveur éveillé : `/actuator/health/liveness`, toutes les 10 minutes. Ne pas surveiller une page qui lit la base.
- La nuit, la première visite réveille le serveur. Avec 0,1 processeur, le serveur répond après environ 2 min 20 sur une machine d'essai (2 min 55 avant de reporter la préparation des accès à la base, voir `StartupWarmup`). Sur Render, compter un peu plus. Les rappels et annulations en retard partent au réveil.
- Pendant ce temps, le site affiche paroisses, horaires et tarifs depuis la dernière copie connue : celle du téléphone, sinon celle de Vercel (`Frontend/church-frontend/api/catalogue.js`, qui utilise `VITE_API_BASE_URL`). Seul l'envoi d'une demande attend le serveur.
- `HIKARI_MIN_IDLE` : `0`. Une connexion inutilisée se ferme après une minute (`HIKARI_IDLE_TIMEOUT_MS`), sinon elle garde la base éveillée.
- Avec Neon, ne pas garder une base PostgreSQL payante chez Render.
- Logos et pièces d'inscription : conservés dans la base (`stored_file`). Le disque n'est qu'une copie de lecture ; aucun disque payant n'est nécessaire. Les fichiers perdus avant cette version sont à envoyer de nouveau.

### SMS (D7 Networks)

Un seul SMS est prévu : le paiement en ligne confirmé. Les autres étapes sont confirmées par e-mail.

| Variable | Rôle |
|----------|------|
| `SMS_ENABLED` | `false` par défaut ; `true` pour envoyer |
| `D7_API_TOKEN` | clé D7, secret du serveur |
| `SMS_SENDER` | nom affiché, 11 caractères au plus (`Missanye`) |
| `SMS_DAILY_LIMIT` | nombre maximum par jour (100) |
| `SMS_UNIT_COST_XOF` | prix estimé d'un SMS, affiché dans « Mes gains » (25) |

Seuls les mobiles togolais reçoivent un SMS. Un envoi douteux n'est jamais recommencé, pour ne pas payer deux fois.

### Flyway

Au premier boot sur base vide, Flyway applique les migrations. Ne pas activer `ddl-auto=update` en prod (`validate` uniquement).

## Déploiement manuel (sans Blueprint)

### API

- Runtime : Docker  
- Region : Frankfurt (même que la DB)  
- Root Directory : `Backend`  
- Dockerfile path : `./Dockerfile` (ou `Backend/Dockerfile` si Root est vide)  
- Context : `Backend`  
- Health : `/actuator/health`  
- Disk : `/app/uploads`  
- Env : `SPRING_PROFILES_ACTIVE=prod` + `DATABASE_URL` (Internal Database URL) + secrets ci-dessus.

### Front

- Static Site  
- Build : `npm ci && npm run build` (root = `Frontend/church-frontend`)  
- Publish : `dist`  
- Rewrite : `/*` → `/index.html`  
- Build env : `VITE_API_BASE_URL`, `VITE_PUBLIC_SITE_URL`

## Smoke test local Docker (API)

BuildKit recommandé (cache Maven `~/.m2`, layered JAR) :

```bash
cd Backend
DOCKER_BUILDKIT=1 docker build -t missanye-api .
docker run --rm -p 8081:8081 \
  -e PORT=8081 \
  -e SPRING_PROFILES_ACTIVE=prod \
  -e DATABASE_URL="postgres://user:pass@host:5432/missanye" \
  -e JWT_SECRET="MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=" \
  -e APP_CORS_ALLOWED_ORIGINS="http://localhost:5173" \
  -e APP_URL="http://localhost:5173" \
  missanye-api
```

Options JVM : variable `JAVA_TOOL_OPTIONS` (pas de shell dans l’`ENTRYPOINT`).
La mémoire est plafonnée dans l’`ENTRYPOINT` (`-Xmx224m`), qui l’emporte sur `JAVA_TOOL_OPTIONS`. Mesuré avec 512 Mo : 414 Mo au plus fort de la charge, tas entièrement occupé. Avec 75 % réservés au tas, le serveur était coupé dès le démarrage dans le même essai ; Render l’a coupé 83 fois du 2 au 20 décembre 2026.
Contrôle automatique : le travail « Image livrée à Render » construit cette image à chaque demande de fusion, la lance avec 512 Mo et lit les pages publiques (`Backend/scripts/verifier_image.sh`).
Réglages essayés et écartés : Java 25 (démarrage à peine plus court, changement de version), assemblage Spring à la construction (aucun gain), compilateur C2 (plus lent au réveil, plus de mémoire).
Healthcheck image : `GET /actuator/health/liveness`.

## Checklist go-live

- [ ] `/actuator/health` → UP  
- [ ] Front charge et appelle l’API (pas d’erreur CORS)  
- [ ] Login admin : cookie `Secure` + `SameSite=None` (hébergement `*.onrender.com`)  
- [ ] Création demande publique + suivi  
- [ ] Recette SasPay et rejeu webhook (si activé)
- [ ] Upload logo paroisse survit à un redeploy (disque)  
- [ ] Domaines custom + TLS (optionnel) pointés vers les deux services  

## Domaines custom (optionnel)

1. Render → chaque service → **Custom Domains**.
2. Mettre à jour `APP_CORS_ALLOWED_ORIGINS`, `VITE_*`, `APP_URL` et le webhook SasPay.
3. Rebuild du static site obligatoire après changement des `VITE_*`.

## Retrait de l'ancien prestataire

Le contrôle préalable du 21 novembre 2026 a retourné zéro paiement historique en attente. Les lignes historiques et leurs colonnes sont conservées. Avant une mise en production ultérieure, relancer le contrôle décrit dans [SASPAY_TESTS.md](SASPAY_TESTS.md) et rapprocher tout nouvel impayé apparu entre-temps.

Omettre une variable d'un Blueprint **ne la supprime pas** d'un service existant. Les champs `sync: false` ne demandent une valeur qu'à la création du Blueprint ; sur un service existant, saisir les variables SasPay dans Environment. Les anciennes variables du prestataire retiré peuvent ensuite être supprimées manuellement après validation du déploiement. Aucun secret n'est nécessaire au frontend ou au desktop.
