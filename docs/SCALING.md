# Montée en charge — Missanye

Checklist opérationnelle pour passer d’un nœud unique à une plateforme résiliente.

## Déjà en place (cette itération)

- Cache **Caffeine** avec TTL (doyennes, types paiement, horaires publics)
- **Rate limiting** IP sur endpoints publics (demandes, OTP, login, horaires, webhooks)
- Webhooks SasPay : signature sur corps brut, ACK après insertion dédupliquée en PostgreSQL ; rapprochement par worker borné sur un ordonnanceur dédié
- Listes demandes paroisse **toujours paginées** (max 100 / page)
- Index SQL listes (`paroisse_id`, `created_at`, `statut_demande`)
- Actuator **Prometheus** (`/actuator/prometheus`)
- Pool Hikari / Tomcat **rééquilibrés** en prod (éviter threads ≫ connexions DB)
- Auth JWT **stateless** (cookie HttpOnly) — compatible multi-pods
- **Fichiers** : magic-bytes, logos redimensionnés/compressés (≤ 512 px), limites séparées, purge scans au rejet, Cache-Control

## Mesures (décembre 2026)

Serveur limité à 0,1 processeur et 512 Mo comme l'offre gratuite de Render, base locale de 40 000 demandes,
serveur déjà en marche. Les personnes s'ajoutent sans que personne ne parte et enchaînent les écrans en trois à
neuf secondes, toutes dans la même paroisse ; une personne sur onze travaille au secrétariat. La base distante de
Neon ajoute son délai.

| Personnes en même temps | Attente médiane | 95 % des pages sous | Échecs |
|---|---|---|---|
| 10 | instantanée | 0,3 s | 0 |
| 50 | 1,6 s | 6,9 s | 0 |
| 100 | 4,9 s | 9,3 s | 0 |
| 200 | 10,1 s | 13,7 s | 0 |
| 400 | 17,1 s | 22,1 s | 0 |

Le serveur rend une dizaine de pages par seconde au plus : au-delà, les demandes attendent leur tour.
Le processeur est la limite, pas la mémoire (350 Mo) ni la base. Une connexion coûte 120 ms de processeur, donc
plus d'une seconde sur cette offre : c'est le prix du chiffrement du mot de passe, à ne pas affaiblir.

- Dix demandes traitées à la fois (`APP_MAX_SIMULTANEOUS_REQUESTS`), les autres attendent à l'entrée. Avec quarante,
  des dépôts échouaient faute de connexion à la base. Avec un processeur entier, essayer 40.
- Le compteur de synchronisation d'une paroisse n'est pris qu'à l'enregistrement final (V58) : deux dépôts ne
  s'attendent plus.
- Une lecture refusée parce que le service est saturé (503) est redemandée une fois par le site, sauf les documents PDF.
- Pages publiques gardées 30 s en mémoire (`PublicCatalogueCache`), vidées à chaque modification du personnel.
- Limites par adresse IP pensées pour les réseaux mobiles, où beaucoup d'abonnés partagent la même adresse.
  Les codes de suivi inconnus ont leur propre limite, plus stricte.

## Avant multi-pods (obligatoire)

1. **Redis** (ou équivalent) pour :
   - cache partagé (`spring.cache.type=redis`)
   - OTP inscription (aujourd’hui en mémoire JVM)
   - rate-limit distribué
   - pages publiques en mémoire (`PublicCatalogueCache`) : un serveur ne vide pas la mémoire de l'autre
2. **Stockage partagé** logos / pièces :
   - volume NFS/PVC **ou** S3/MinIO (garder `StoredFileService` comme façade)
   - `APP_STORAGE_ROOT` hors du pod éphémère
3. Reverse-proxy (nginx / Traefik) :
   - TLS, gzip, timeouts
   - restreindre `/actuator/**` au réseau interne
4. Postgres :
   - connexion pooling (PgBouncer) si > 2 pods
   - backups + monitoring connexions

## Stockage fichiers (bonnes pratiques)

| Asset | Limite | Traitement | Cache HTTP |
|-------|--------|------------|------------|
| Logo paroisse | 2 Mo entrée → JPEG/PNG optimisé | resize max 512 px, strip meta | `private, max-age=86400` |
| Mandat / CNI | 5 Mo | magic-bytes PDF/JPEG/PNG | `private, no-store` |

- Ne jamais committer `uploads/` (gitignore).
- Au **rejet** d’inscription : suppression des scans (PII).
- Prochaine étape prod : adaptateur S3 + URLs signées pour les pièces d’identité.

## Variables utiles

```bash
HIKARI_MAX_POOL_SIZE=30
APP_MAX_SIMULTANEOUS_REQUESTS=40
APP_RATE_LIMIT_ENABLED=true
APP_RATE_LIMIT_PUBLIC=300
APP_RATE_LIMIT_DEMANDE=60
APP_RATE_LIMIT_CODE=120
APP_RATE_LIMIT_PAYMENT=60
APP_RATE_LIMIT_UNKNOWN_CODE=10
APP_PUBLIC_CACHE_SECONDS=30
APP_RATE_LIMIT_AUTH=8
APP_STORAGE_ROOT=/var/lib/missanye/uploads
APP_STORAGE_MAX_LOGO_BYTES=2097152
APP_STORAGE_LOGO_MAX_SIDE=512
```

## Observabilité

- Health : `/actuator/health`
- Métriques : `/actuator/prometheus` → Grafana / Datadog
- Surveiller : Hikari active/pending, Tomcat busy, 429 rate-limit, latence webhook

## Front

- React Query : cache 5–30 min, pas de refetch au focus
- Routes lazy + chunks vendor
- Horaires publics : échantillon aléatoire côté UI (payload complet encore mis en cache API 5 min)
