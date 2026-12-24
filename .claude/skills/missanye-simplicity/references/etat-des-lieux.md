# État des lieux du 24 décembre 2026

Mesuré par `scripts/ux_check.mjs` (19 écrans × 3 vues, API simulée) et relu sur captures, au commit `127e8a5`. Les défauts du parcours fidèle (barre mobile, résumé, statuts, retour de paiement, toast, exemple de code) ont été corrigés depuis et retirés de la liste. **Vérifier que le défaut existe encore avant d'agir**, et retirer la ligne une fois corrigé.

## À corriger en premier

| # | Écran | Ce que vit la personne | Où | Impact | Effort |
|---|---|---|---|---|---|
| 6 | Admin mobile | Champs de 14 px : l'iPhone zoome à chaque saisie | `global.css`, `.input`, `.select` | Majeur | S |
| 7 | Admin demandes et paiements | Recherche et filtre sans libellé | `RequestsPage.jsx`, `PaymentsPage.jsx` | Majeur | S |
| 9 | Partout | Bulles « ? » de 20 px et liens de connexion sous 24 px | `.help-tip-trigger`, `.auth-text-link` | Majeur | S |
| 10 | Menu paroisse | Jusqu'à 16 entrées à plat, sans regroupement | `Sidebar.jsx` | Majeur | M |

## Ensuite
- Contraste des étiquettes jaunes : 4,42:1 ; « Formules » sur Offres : 2,51:1.
- « OTP » dans l'inscription d'une paroisse, « tenant » et « SaaS » côté plateforme.
- `window.confirm` dans liturgie, chorales, quêtes et pastorale au lieu de `AppDialog`.
- Tableau de bord mobile : trois hauteurs d'écran, avec quatre compteurs avant toute liste.
- Inscription paroisse : deux `h1`.
- Accueil : l'application Windows passe avant les horaires, alors que le visiteur est d'abord un fidèle.

## Déjà bien, à préserver
Dépôt sans compte, trois étapes, brouillon conservé, suivi par téléphone, thème sombre, lien d'évitement, focus visible, dialogue accessible, aucun débordement horizontal à 360 px.
