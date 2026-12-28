# Interface desktop et adaptation aux écrans

L'application de bureau reprend le site : même logo, mêmes bleu et or adoucis,
même police (Figtree), mêmes mots. Une page porte un titre et un seul bouton
principal ; les actions rares sont des liens. Le menu n'a pas d'icônes, seulement
des mots.

## Organisation

- **Aujourd'hui** : retrouver une demande, ce qui attend une réponse ou un
  paiement, puis les messes du jour avec leur nombre d'intentions.
- **Nouvelle demande** : une seule page. L'intention (avec des débuts de phrase),
  la personne, le jour sur un calendrier ouvert, puis l'heure. Le tarif courant est
  choisi d'office ; « Autre demande » ouvre les neuvaines et messes spéciales.
  « Enregistrer et encaisser » relit la demande et enregistre le paiement en espèces
  dans la même fenêtre.
- **Demandes** : liste filtrée par « À traiter », « À venir » ou « Toutes », puis la
  fiche avec une seule action mise en avant (accepter, encaisser ou imprimer).
- **Intentions à lire**, **Paiements**, **Brouillons et envois**.
- **Comptes et quêtes**, **Vie de la paroisse**, **Réglages** : trois groupes qui se
  déplient un à la fois. Chaque rubrique s'ouvre dans la même fenêtre : une liste,
  puis la fiche choisie.

Une rubrique n'apparaît que si la personne en a le droit. Quitter une fiche modifiée
demande toujours une confirmation.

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

Le menu garde toujours ses libellés. Le formulaire passe de deux colonnes à une
seule quand la place manque. La fiche d'une demande se place à côté de la liste
lorsque la largeur le permet, sinon elle la remplace, avec un lien « Retour à la
liste ». La fenêtre s'ouvre en 1280 × 800, ou moins si l'écran est plus petit.
Les actions utilisent des conteneurs qui
passent à la ligne.

## Vérification

Les tests JavaFX vérifient les fenêtres en 900 × 600, 1024 × 768, 1366 × 768,
1600 × 1000 et 1920 × 1080 unités logiques. Ils contrôlent la navigation, la
conservation d'une saisie, l'ouverture d'une demande depuis l'accueil et l'accès
aux actions après défilement. Les captures sont produites dans
`Desktop/target/desktop-*.png` et `Desktop/target/bureau-*.png` et publiées par le workflow Windows dans
**Missanye-Interface-Previews**.

Les tests qui demandent un serveur réel ne sont pas exécutés par défaut. Les tests
headless ne remplacent pas une recette manuelle Windows à 100 %, 125 % et 150 %,
notamment pour les polices et le comportement du système de fenêtres.

L’identité visuelle utilise le logo Missanye bleu et or dans la connexion, le
menu latéral et les icônes Windows. Le nom de la paroisse remplace les choix de
serveur et de paroisse dans le parcours utilisateur normal ; voir
[le déploiement paroissial](DESKTOP_PAROISSE.md).
