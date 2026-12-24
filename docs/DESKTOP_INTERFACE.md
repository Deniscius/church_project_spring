# Interface desktop et adaptation aux écrans

Les FXML fournis (`home.fxml`, `home-view.fxml`, `hello-view.fxml`,
`register.fxml`, `categories.fxml`, `products.fxml`) ont servi de références
visuelles : navigation latérale, accueil synthétique, identité bleue, titres
hiérarchisés, cartes et tableaux accompagnés d'actions. Les vues Missanye sont
implémentées pour JavaFX 17 et pilotées par les contrôleurs métier existants.
Les icônes de navigation sont des tracés vectoriels embarqués dans le FXML.

## Organisation

- **Tableau de bord** : accès rapides, trois cartes cliquables (demandes, envois
  en attente, éléments à vérifier) et aperçu de cinq demandes. Un clic ou Entrée
  ouvre la demande et efface une recherche précédente. Les cartes ne déclenchent
  aucun envoi.
- **Nouvelle demande** : quatre groupes. Le montant, les erreurs et « Finaliser »
  restent visibles en bas. Les autres dates n'apparaissent que pour un forfait à
  plusieurs célébrations. Une relecture complète précède la finalisation.
- **Demandes et paiements** : recherche, filtres, nombre de résultats, puis fiche
  et actions de la demande sélectionnée. Un encaissement impossible est expliqué.
- **Activité paroissiale** : suivi en clair ; seules les actions utiles à la ligne
  choisie sont proposées.
- **Gestion et compte** : chaque entrée ouvre uniquement ses rubriques, en onglets.
  **Paramètres** conserve l'accès à toutes les rubriques et aux mises à jour.

En mode paroisse, le nom de la paroisse et « Actualiser » sont dans l'en-tête.

## Règles à conserver

- Aucun code interne à l'écran : passer par `ScreenFormats` et `ParishModules.label`.
- Dates en français quel que soit Windows (`Locale.FRANCE` au démarrage).
- Téléphone : huit chiffres sont complétés avec +228, comme sur le site.
- Une erreur est rouge, désigne le champ et y place le curseur.
- Une suppression n'est jamais le bouton par défaut et nomme l'élément concerné.
- Texte d'au moins 12 px, contraste d'au moins 4,5:1 pour les textes secondaires.
- Raccourcis : Ctrl+N nouvelle demande, Ctrl+F recherche, Ctrl+S brouillon,
  F5 actualiser.

## Dimensionnement

Les dimensions JavaFX sont logiques : Windows applique ensuite la mise à
l'échelle de l'écran. La fenêtre principale et les dialogues utilisent la zone
visible du moniteur. Les conteneurs redimensionnent leurs enfants ; les pages
longues restent accessibles par défilement.

| Largeur logique | Navigation | Contenu |
|---|---|---|
| Moins de 1180 | Rail d'icônes de 76 unités, infobulles et noms accessibles | Plus de place pour les formulaires et les tableaux |
| À partir de 1180 | Menu de 244 unités avec libellés | Tableau de bord et listes étendus |

Les cartes de synthèse se répartissent sur une à trois colonnes selon leur
largeur disponible. Pour une hauteur inférieure à 800 unités, les marges sont
réduites. Les colonnes de tableau ont une largeur minimale lisible ; en dessous
de 780 unités disponibles pour le tableau, le défilement horizontal permet de
consulter les colonnes restantes. La fenêtre s'ouvre en 1280 × 800, ou moins si
l'écran est plus petit, afin d'afficher les libellés du menu. Les actions utilisent des conteneurs qui
passent à la ligne.

## Vérification

Les tests JavaFX vérifient les fenêtres en 900 × 600, 1024 × 768, 1366 × 768,
1600 × 1000 et 1920 × 1080 unités logiques. Ils contrôlent la navigation, la
conservation d'une saisie, l'ouverture d'une demande depuis l'accueil et l'accès
aux actions après défilement. Les captures sont produites dans
`Desktop/target/desktop-*.png` et publiées par le workflow Windows dans
**Missanye-Interface-Previews**.

Le passage de validation de cette refonte a réussi 44 tests ; les deux tests
optionnels avec backend réel ne sont pas exécutés par défaut. Les tests
headless ne remplacent pas une recette manuelle Windows à 100 %, 125 % et 150 %,
notamment pour les polices et le comportement du système de fenêtres.

L’identité visuelle utilise le logo Missanye bleu et or dans la connexion, le
menu latéral et les icônes Windows. Le nom de la paroisse remplace les choix de
serveur et de paroisse dans le parcours utilisateur normal ; voir
[le déploiement paroissial](DESKTOP_PAROISSE.md).
