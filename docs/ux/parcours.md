# Parcours et règles métier

Ce fichier décrit l'intention de chaque parcours. En cas de différence, le code fait foi.

## Fidèle

**Déposer** (`/demande`, `NewRequestPage`) : deux étapes. 1. Intention, paroisse et messe sur la même page → 2. Relecture, téléphone, e-mail et « Payer 2 204 F CFA » → la page SasPay s'ouvre directement. Huit touchers de l'accueil au paiement.
- La paroisse de la dernière demande est reprise (`utils/lastParish.js`), avec « Changer » à côté ; s'il n'y en a qu'une, elle est choisie d'office. La liste s'ouvre sur place, la recherche n'apparaît qu'au-delà de quatre paroisses.
- Les prochaines messes (trois jours et le dimanche suivant) se choisissent d'un seul toucher. « Autre jour » ouvre le calendrier.
- Le prix comprend les frais dès le choix de la messe (`usePricesWithFees`), une fois par jour ; « dès » quand il change avec le réseau. Si les frais sont inconnus, l'écran le dit. Au secrétariat, ce sont les tarifs de la paroisse.
- Le numéro togolais propose T-Money ou Flooz (`networkOfPhone`) ; un choix fait à la main n'est jamais remplacé. Réseau reconnu : une ligne et « Changer » ; sinon, la liste s'ouvre.
- L'étape est dans l'adresse (`?etape=2`) : le bouton retour du téléphone ramène à la question d'avant.
- Seules les messes réellement possibles sont proposées (`utils/celebrationSlots.js`) : délai, jours autorisés, messe unique, honoraire du créneau. Le tarif suit la messe choisie.
- Obligatoires : intention et téléphone. L'e-mail le devient pour une messe spéciale ou un paiement en ligne ; le champ n'apparaît qu'à ce moment-là.
- Le brouillon est gardé dans l'onglet (`publicDemandeDraft.context`). Ne pas casser cette conservation.
- Arriver depuis un horaire pré-remplit la paroisse et le créneau. C'est le chemin le plus court : le favoriser.
- Avant de confirmer, la personne relit sur le même écran : intention, paroisse, date, heure, montant.
- Validation dans `utils/publicDemandeValidation.js`, alignée sur le backend. Délai minimum selon le type (24 h par défaut), fuseau Africa/Lome.

**Suivre** (`/suivi`) : par code. Beaucoup l'auront perdu : avec le téléphone de la demande, le code repart à l'adresse e-mail donnée ce jour-là, sinon le secrétariat le redonne. L'écran n'affiche jamais les codes et ne dit pas si un numéro est connu : une intention est intime, et un numéro de téléphone n'est pas un secret. Le résultat répond d'abord à « Où en est ma demande ? » et « Que dois-je faire ? », puis donne le détail.

**Payer** (`/paiement`) : après une demande, l'écran montre le code et ouvre SasPay tout seul, une seule fois (`goToPayment(…, { open: true })`). Il ne redemande rien, sauf si l'ouverture échoue ou si la personne revient. TMoney, Flooz ou carte, sur la page SasPay. Les espèces ne sont pas proposées en ligne. L'écran de retour peut arriver avant la confirmation : c'est le moment le plus anxiogène, le soigner.

**À chaque étape**, un recours visible : appeler ou voir la paroisse, si ses coordonnées sont disponibles.

## Paroisse (admin)

Priorité aux gestes quotidiens : traiter les demandes en attente, encaisser au guichet, sortir la feuille d'intentions. L'accueil « Aujourd'hui » mène directement à ces trois-là : la date, la recherche, ce qui reste à faire, les messes du jour.
- **Espèces : à la paroisse seulement.** Le fidèle vient au secrétariat, et c'est le secrétaire qui saisit sa demande (« Nouvelle demande », sur une page) puis encaisse. Le site public ne propose que le paiement en ligne, avec un e-mail que SasPay exige.
- Une recherche unique (nom, téléphone, code) vaut mieux que quatre filtres ouverts : filtres repliés, avec leur nombre actif.
- Menu court : quatre entrées de tous les jours (Aujourd'hui, Demandes, Intentions à lire, Paiements), le reste replié en trois groupes (Comptes et quêtes, Vie de la paroisse, Réglages). Sur téléphone, une barre en bas donne les trois premières et le menu. Le nombre à côté de « Demandes » compte les réponses et les encaissements à faire.
- Sur mobile, une fiche montre d'abord qui, quand, payé ou non, puis l'action. Le reste s'ouvre à la demande.
- **Intentions à lire** : le jour en onglets, une ligne par intention, « Messe célébrée » dès que l'heure est passée. On imprime messe par messe : une feuille par messe, jamais deux messes sur la même page. C'est une liste en grands caractères, partagée avec l'application de bureau (`CelebrationSheetPdf`).
- **Trésorerie** : l'argent payé en ligne et les espèces du secrétariat sont deux onglets, jamais additionnés. Un seul geste : demander le virement.
- **Quêtes** : choisir la messe, écrire les montants, recompter. Une autre personne valide ; un comptage validé se corrige par une ligne inverse, il ne s'efface pas.
- **Noms des quêtes** : chaque paroisse les choisit et dit quand les proposer. Au départ : l'offertoire à chaque messe ; le premier dimanche du mois, la quête impérée, les natifs du lundi au dimanche, puis le remerciement. Une quête renommée ou retirée garde son ancien nom dans les comptages validés.
- **Nomination** : la paroisse déclare « Quitte la paroisse », ou la plateforme nomme directement ailleurs. L'accès à l'ancienne paroisse s'arrête aussitôt, sessions ouvertes comprises ; la personne garde son compte.
- **Équipes liturgiques** : le mois, puis une page par messe où chaque service a sa liste de noms. Une personne absente ou déjà prise est grisée avec la raison. Changer une équipe déjà formée demande un motif.
- **Équipes liturgiques, avec le suivi** (ouvert paroisse par paroisse) : on arrive sur « À régler », jamais sur une liste entière. N'y figurent que les messes où quelqu'un manque, est indisponible ou n'a pas répondu à temps ; le curé et les vicaires y trouvent aussi les équipes prêtes à valider. Une ligne par messe, une colonne par service ; sur téléphone, seulement ce qui est à régler. Chaque réponse a un signe **et** un mot. Un silence ne vaut jamais un oui.
- **La messe** : une ligne par service avec sa réponse et ses deux gestes, « Noter la réponse » et « Changer ». La liste des remplaçants montre d'abord ceux qui sont libres et servent le moins ; une personne absente ou déjà prise est grisée avec la raison. Le motif du changement s'écrit tout seul dans l'historique. Après la messe, tout le monde est coché : on ne décoche que les absents.
- **Clergé** (avec le suivi) : le curé et ses collaborateurs directs, avec leur prochaine messe. Un départ se note avec son dernier jour ; l'écran dit avant de confirmer ce qui va se passer pour le compte et pour les messes prévues.
- Rôles et permissions : `constants/roles.js`, `docs/ROLES_TENANTS.md`. Tester l'écran avec chaque rôle concerné ; un menu vide ou un bouton interdit est un défaut.

### Réglages
- **Horaires** : la semaine se lit d'un coup d'œil, on touche une messe pour la changer. Une même messe s'ajoute à plusieurs jours à la fois. Les fêtes ont une date précise et peuvent remplacer les messes du jour.
- **Messes et tarifs** : une seule page pour ce que les fidèles demandent et les prix. Une demande a au plus trois tarifs : semaine, dimanche, messe spéciale. Sans tarif, elle reste invisible ; après sa création on passe donc directement au prix. Un tarif supprimé peut être recréé avec le même nom.
- **Équipe** : le rôle se choisit avec une phrase qui dit ce que la personne pourra faire. L'identifiant et le mot de passe se remettent en main propre, ils ne s'affichent qu'une fois. Ensuite, seuls le rôle et l'accès changent ici ; le reste appartient à la personne, dans son profil.
- **Vie pastorale** : agenda, personnes, groupes, années. L'année se déduit de la date. Le secrétariat prépare, le curé ou l'administrateur confirme.

### Agenda, groupes et catéchèse
Pour les paroisses où la plateforme les a ouverts ([règles](../specifications/AGENDA_PROGRAMMES_ET_CATECHESE.md)).
- **Agenda** : une semaine à la fois, tout au même endroit. On touche une activité pour dire si elle a eu lieu.
- **Groupes et chorales** : qui a remis son programme, qui l'attend encore. Vérifier montre d'abord ce qui bloque, puis ce qui est prêt.
- **Lien du responsable** : aucune connexion, un seul programme, les mêmes questions que dans l'espace paroisse.
- **Inscrire** : une seule page. Seuls le nom, les prénoms, le baptême et le groupe sont exigés ; « À vérifier » évite de bloquer quelqu'un qui n'a pas son acte.
- **Faire l'appel** : le catéchiste arrive droit sur sa liste, tout le monde est coché, il décoche les absents. Le bouton dit combien.

## Plateforme

- **À faire** : page d'arrivée. Une ligne par sujet qui attend (inscriptions, accès à ouvrir, virements, abonnements, erreurs), rien d'autre. Puis la part de la plateforme et la recherche d'une paroisse.
- **Une paroisse** : tout est sur sa fiche, c'est-à-dire l'abonnement, les coordonnées, le compte bancaire et les personnes. Les autres listes (abonnements, doyennés, utilisateurs) y mènent.
- **Inscription** : lire le dossier, ouvrir les deux documents dans la page, accepter ou refuser. L'accès s'ouvre ensuite avec l'abonnement, au même endroit. Les documents sont effacés après la réponse.
- **Virements** : le compte à créditer se copie, la référence de la banque est obligatoire. Un refus rend la somme au solde de la paroisse. Seul le comptable de la plateforme peut les faire.
- **Utilisateurs** : une seule liste, avec la paroisse de chacun. On n'ajoute une personne qu'à une paroisse dont l'accès est ouvert.
- **Toutes les demandes** : la recherche porte sur toutes les paroisses, côté serveur (`/demandes?q=`).
- **Aider une paroisse** agit sur des données réelles : le bandeau reste visible et nomme la paroisse. Ouvrir une page de la plateforme referme la paroisse. Même règle pour le modèle des nouvelles paroisses.

## Tester avec de vraies personnes

Cinq personnes suffisent pour voir les gros problèmes. Donner la tâche, se taire, noter où elles s'arrêtent :
1. « Demandez une messe pour votre grand-mère, dimanche prochain. »
2. « Vous avez perdu votre papier. Retrouvez votre demande. »
3. (Secrétariat) « Une dame vient payer la messe de samedi en espèces. »

Noter : terminé sans aide ou non, durée, erreurs. Demander ensuite « Qu'est-ce qui va se passer maintenant ? » : la réponse révèle si l'écran a été compris.
- **Demandes** : trois listes au lieu de filtres à combiner. « À traiter » (réponse attendue, ou messe proche encore impayée) s'ouvre par défaut et porte le même nombre que le menu. Une recherche porte toujours sur toutes les demandes. Le tri, le filtre et le compte se font sur le serveur (`/demandes/paroisse/{id}/liste`).
- **Une demande** : l'encadré ne montre que l'étape suivante (accepter, encaisser ou imprimer le reçu). Le reste est dans « Autres actions ». Changer le jour reprend le choix de messe du fidèle et n'est possible qu'avant le paiement.
- **Réponse à une messe spéciale** : elle part par e-mail au fidèle, acceptée ou non.
