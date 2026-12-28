# Composants et styles à réutiliser

Tout est dans `src/components/ui/` et `src/styles/global.css` (feuille globale ; `public.css` la complète pour les pages publiques, sous `html[data-site="public"]`, `admin.css` pour l'espace connecté, `auth.css` pour la connexion ; les couleurs sont communes et ne se définissent que dans `global.css` ; `index.css` et `App.css` sont des restes du modèle Vite). Avant de créer un composant, chercher s'il existe.

| Besoin | Utiliser | À savoir |
|---|---|---|
| Titre de page | `PageHeader` | Fournit le `h1` et déduit le retour pour les pages connues. Ne pas ajouter un autre `h1`. |
| Bouton | `AppButton` | `primary` (1 par écran), `secondary`, `ghost`, `danger`. `loading` bloque le double envoi. `size="sm"` : trop petit pour une action principale sur mobile. |
| Lien ayant l'air d'un bouton | `<Link className="btn …">` | Un lien va quelque part, un bouton fait quelque chose. |
| Libellé + aide | `FieldLabel` (dans `HelpTip.jsx`) | Toujours passer `htmlFor`. L'aide indispensable s'écrit en clair sous le champ, pas dans la bulle « ? ». |
| Champs | `AppInput`, `AppTextarea`, `AppSelect` | `AppSelect searchable` pour les longues listes. Ils ne portent pas de libellé eux-mêmes. |
| Téléphone | `PhoneField` | Pays + numéro national, Togo par défaut. Ses champs ont pour id `<id>-country` et `<id>-national` : viser ce dernier avec `htmlFor`. |
| Erreur de formulaire | `FormError` + `useScrollToError` | Résumé en haut, **en plus** de l'erreur sous le champ. |
| Message | `AppAlert` | `role="alert"` interrompt le lecteur d'écran : pour les vraies alertes. |
| Confirmation | `AppDialog` | Gère focus, Échap et occupation. `danger` pour le définitif. Remplace `window.confirm`. |
| Étapes (public) | `public/demande/StepFrame` | Retour, progression, une question, un seul bouton. |
| Choix d'un jour (public) | `ui/MonthCalendar` | Seuls les jours possibles se touchent. |
| Choix d'une heure | `ui/TimePicker` | L'heure, puis les minutes. Remplace `type="time"`. |
| Liste de liens (public) | `.line-list` et `.line-link` avec `Chevron` | Une ligne par choix, 56 px de haut. |
| Attente ou erreur (public) | `public/LoadState` | Toujours avec « Réessayer ». |
| Logo, église | `BrandLogo`, `public/ChurchArt` | Tracés dans `ui/logoPaths.js`. `tone="clair"` sur fond sombre. |
| Chargement / vide | `AppLoading`, `AppEmptyState` | `AppEmptyState` n'a pas d'action : ajouter un bouton à côté quand il y a une suite logique. |
| Choisir une liste | `ViewTabs` | Cinq choix au plus. Le nombre ne s'affiche que s'il appelle une action. |
| Liste d'éléments à ouvrir | `.rows` et `.row-link` | Une ligne = un lien. À la place d'un tableau dès qu'il s'agit de choisir. `.row-link--wide` range la date et l'état sous le nom sur téléphone. |
| Un choix à expliquer | `ChoiceList` | Boutons radio, une phrase sous chaque choix. Pour deux ou trois mots sans explication : `ViewTabs`. |
| Une option oui / non | `CheckLine` | Toute la ligne se touche. |
| Jours de la semaine | `WeekDaySelector` | Du lundi au dimanche. Pour les écrire : `describeDays` (« du lundi au samedi »). |
| Formulaire sur une page | `.page-form` | 640 px de large, un bouton en bas, le rare dans `<details className="more">`. |
| Passer d'un mois à l'autre | `MonthNav` | |
| Un montant important | `.sum`, plusieurs `.sums` | |
| Passer d'une page à l'autre | `Pager` | Invisible quand tout tient sur une page. |
| Erreur de chargement | `LoadError` | Toujours avec « Réessayer ». |
| Statut | `.row-state`, avec `.due` si quelque chose attend | Un mot, jamais la couleur seule. Libellés : `demandeState`, `subscriptionState`, `statusMapper.js`. |
| Abonnement d'une paroisse | `SubscriptionCard` | Fiche et dossier d'inscription. N'affiche que les actions permises au compte. |
| Lire ou enregistrer côté plateforme | `hooks/queries/usePlatform.js` | `usePlatformSave` relit les listes avant de passer à la suite. |
| Reçu PDF | `ReceiptPreviewButton` | |
| Montant, date, heure | `utils/formatCurrency`, `formatDate`, `formatTime` | Jamais de formatage à la main. |
| Texte d'aide | `constants/helpTips.js` | Source unique. |
| Routes | `ROUTES` dans `constants/routes.js` | |

## Styles
- Couleurs, rayons et espaces : uniquement les variables de `global.css` (`--primary`, `--muted`, `--surface`, `--space-4`…). Elles gèrent le thème sombre ; une couleur en dur le casse.
- Préférer une classe à `style={{…}}`.
- `--accent` (or) sur fond clair est sous 4,5:1 : décor ou grand texte seulement.
- L'admin est réduit de 5 % (`--scale`), et ses champs mesurent 14 px : les remonter à 16 px sur mobile.
- Points de rupture courants : 640, 900 et 960 px. En réutiliser un plutôt que d'en créer.
- Les listes de menu sont dans `components/admin/adminNav.js`, filtrées par permission. Masquer un écran ne remplace pas le contrôle du backend.

## Avant de finir
- [ ] Vu à 360 px, 320 px et 1280 px, en clair et en sombre
- [ ] Parcouru au clavier seul
- [ ] États chargement, vide, erreur et succès vus
- [ ] Texte long (nom de paroisse, intention de 500 caractères) sans débordement
- [ ] Script relancé, aucun nouveau défaut
