# État des lieux du 24 décembre 2026

Mesuré par `scripts/ux_check.mjs` (19 écrans × 3 vues, API simulée) et relu sur captures, au commit `127e8a5`. Rien n'était corrigé à cette date. **Vérifier que le défaut existe encore avant d'agir**, et retirer la ligne une fois corrigé.

## À corriger en premier

| # | Écran | Ce que vit la personne | Où | Impact | Effort |
|---|---|---|---|---|---|
| 1 | Demande, mobile | La barre « Étape 1/3 » recouvre le champ intention et ne prend pas toute la largeur. Avec l'en-tête, 34 % de la hauteur masqués | `global.css`, `.public-demande-aside` sous 960 px : `align-self: start` jamais annulé, « Recommencer » et l'intitulé dans la barre | Bloquant | S |
| 2 | Demande étape 3, mobile | « Vérifiez le résumé », mais il est masqué (`.demande-summary-desktop`). On confirme sans relire | `NewRequestPage.jsx`, `global.css` | Bloquant | S |
| 3 | Suivi, paiement, admin | Statuts bruts : `NON_PAYE`, `EN_ATTENTE` | appels à `AppBadge` sans `label`, `statusMapper.js` | Majeur | S |
| 4 | Retour de paiement | « Vérification du statut en cours (webhook / API)… » au moment le plus inquiétant | `PublicPaymentPage.jsx` | Majeur | S |
| 5 | Demande, erreur, mobile | Le toast « 2 points à corriger » cache le bouton et répète le bandeau | `NewRequestPage.jsx`, `.toast-host` | Majeur | S |
| 6 | Admin mobile | Champs de 14 px : l'iPhone zoome à chaque saisie | `global.css`, `.input`, `.select` | Majeur | S |
| 7 | Admin demandes et paiements | Recherche et filtre sans libellé | `RequestsPage.jsx`, `PaymentsPage.jsx` | Majeur | S |
| 8 | Suivi | L'exemple « Ex. DEM-XXXX » ne ressemble pas à un vrai code `MS-…` | `TrackingPage.jsx` | Majeur | S |
| 9 | Partout | Bulles « ? » de 20 px, « Recommencer » et liens de connexion sous 24 px | `.help-tip-trigger`, `.demande-reset-link`, `.auth-text-link` | Majeur | S |
| 10 | Menu paroisse | Jusqu'à 16 entrées à plat, sans regroupement | `Sidebar.jsx` | Majeur | M |

## Ensuite
- « Recommencer » efface toute la saisie sans confirmation (`NewRequestPage.jsx`).
- Paiement : la règle sur le comptant est répétée deux fois dans le premier écran.
- Contraste des étiquettes jaunes : 4,42:1 ; « Formules » sur Offres : 2,51:1.
- « OTP » dans l'inscription d'une paroisse, « en session » dans suivi, paiement et facture, « tenant » et « SaaS » côté plateforme.
- `window.confirm` dans liturgie, chorales, quêtes et pastorale au lieu de `AppDialog`.
- Tableau de bord mobile : trois hauteurs d'écran, avec quatre compteurs avant toute liste.
- Inscription paroisse : deux `h1`.
- Accueil : l'application Windows passe avant les horaires, alors que le visiteur est d'abord un fidèle.

## Déjà bien, à préserver
Dépôt sans compte, trois étapes, brouillon conservé, suivi par téléphone, thème sombre, lien d'évitement, focus visible, dialogue accessible, aucun débordement horizontal à 360 px.
