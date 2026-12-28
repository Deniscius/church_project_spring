# Site Missanye

Site public, espace paroisse et espace plateforme. React 19, React Router, TanStack Query et Vite.

## Lancer

Le serveur doit tourner sur le port 8081 (voir le [README principal](../../README.md)).

```bash
cp .env.example .env
```

```bash
npm ci && npm run dev
```

`VITE_API_BASE_URL=/api` passe par le relais de Vite en local. En ligne, donner l’adresse complète du serveur.

## Où trouver quoi

| Dossier de `src/` | Contenu |
| --- | --- |
| `pages/public`, `pages/admin`, `pages/superadmin` | Un fichier par écran |
| `components/ui` | Boutons, champs, dialogues communs |
| `components/admin/adminNav.js` | Menus et permissions |
| `app/router`, `constants/routes.js` | Adresses des pages |
| `services` | Appels au serveur |

## Avant de proposer un changement

```bash
npm run lint && npm run build
```

`scripts/ux_check.mjs` ouvre les écrans avec des données simulées et mesure contraste, taille des boutons et débordements, sur ordinateur et téléphone. Les essais de navigateur sont décrits dans [tests/README.md](tests/README.md). Les règles d’interface sont dans [docs/ux](../../docs/ux/README.md).
