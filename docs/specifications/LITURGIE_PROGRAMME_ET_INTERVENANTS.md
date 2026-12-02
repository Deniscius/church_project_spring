# Planning lié au programme paroissial et intervenants

Évolution locale du lot liturgique, intégrée avec le lot 2 encore non publié. Aucun push ni déploiement n’est effectué. La migration V47 suit les migrations existantes, y compris V46 des quêtes.

## Une source de vérité pour les messes

Les messes du planning sont issues de la même résolution du programme que les demandes de messe : horaires hebdomadaires du tenant, créneaux ponctuels, messe unique, journée personnalisée et retour à la grille hebdomadaire. Il n’y a pas de seconde grille horaire pour les messes.

La consultation du planning matérialise les créneaux à venir de la période demandée sous forme de brouillons, sans doublon. Cette dérivation du programme est automatique, y compris pour un lecteur autorisé ; elle ne lui donne pas les droits de modifier les horaires, les équipes ou la publication. Les messes déjà passées ne sont pas inventées rétrospectivement depuis la grille actuelle.

Chaque occurrence conserve un lien avec l’horaire source, sa date et, lors d’une personnalisation, son origine hebdomadaire. Un créneau hebdomadaire produit des occurrences datées distinctes : une équipe de dimanche n’est pas appliquée automatiquement aux dimanches suivants.

Une modification via les services d’horaires réconcilie immédiatement les occurrences futures existantes dans la même transaction. La consultation réconcilie aussi les écarts de source restants. Le web se rafraîchit toutes les 30 secondes et le desktop reprend l’actualisation de sa rubrique active. Les formulaires ouverts gardent leur version : un changement concurrent provoque un refus explicite de sauvegarde plutôt qu’un écrasement.

## Effet des modifications

| Modification | Résultat |
| --- | --- |
| Heure ou jour d’un horaire hebdomadaire | Déplacement des occurrences futures concernées ; identifiants et équipes conservés |
| Date/heure d’un créneau ponctuel | Déplacement de l’occurrence concernée avec son équipe |
| Personnalisation d’une journée | Rattachement par identifiant de source fourni par les clients ; anciennes données compatibles rapprochées à heure identique ou lorsque le remplacement est strictement un pour un |
| Retour au programme hebdomadaire | Réutilisation de la filiation de la source pour retrouver l’occurrence et son équipe |
| Créneau retiré/désactivé ou masqué par une exception | État « retiré du programme », conservation de l’équipe et de l’historique ; publication bloquée |
| Modification créant un conflit/une absence | L’horaire source est répercuté ; équipe conservée, état à vérifier et publication bloquée tant que le conflit demeure |
| Changement temporel d’une messe publiée | Retour en brouillon pour vérification ; aucune republication automatique |
| Changement concernant une messe passée ou déjà commencée | Historique conservé, sans déplacement automatique |

Les cas ambigus ne sont pas rapprochés par position arbitraire. L’ancienne équipe reste sur le créneau retiré pour être reprise explicitement sur le bon créneau. Les transferts d’un horaire entre paroisses sont refusés : créer un horaire dans l’autre paroisse.

La date, l’heure et le libellé d’une messe liée sont en lecture seule dans la fiche liturgique ; utiliser la rubrique Horaires ou le programme du jour pour les modifier. Le lieu et la fin restent ajustables. Comme les horaires existants n’ont pas de durée, une durée initiale **indicative d’une heure** est proposée en brouillon et conservée lors des déplacements. Elle doit être ajustée avant publication selon la célébration réelle.

Les offices indépendants (adoration, confession, réunion, Passion, autre) peuvent toujours être saisis séparément. La création d’une messe hors du programme est refusée côté serveur. Une ancienne messe manuelle est rattachée automatiquement seulement si elle est l’unique messe exactement au même instant ; les autres cas restent signalés à reprendre, sans fusion d’équipes.

Aucune intention payée ni recette n’est déplacée. Les comptages dont une célébration liée a changé doivent être revus avant soumission/validation ; les écritures financières validées restent immuables.

## Intervenants liturgiques

- Personnes, prêtres et groupes distincts ; aucun compte applicatif obligatoire.
- Services autorisés explicitement sélectionnables. Le sélecteur d’affectation ne propose que les intervenants actifs habilités pour le service choisi.
- Célébrant et concélébrant nécessitent la catégorie prêtre ; les fonctions applicatives ne sont pas assimilées automatiquement à un ministère religieux.
- Réutilisation d’une chorale existante de la paroisse avec identifiant stable, sans recréer cette chorale. Son nom et son activité restent ceux de la rubrique Chorales.
- Modification du nom et des habilitations avec contrôle de version. Une habilitation nécessaire à une équipe future ne peut être retirée avant remplacement.
- Archivage/réactivation sans suppression de l’historique. Un intervenant encore affecté à une célébration future doit d’abord être remplacé. Une chorale désactivée doit être réactivée dans sa rubrique source.
- Recherche et affichage facultatif des intervenants inactifs. La catégorie d’une personne déjà affectée est conservée pour la cohérence de l’historique.

Les services par défaut servent de point de départ : célébration pour les prêtres, lectures/psaume pour les personnes, chorale/association/servants/Fidei custos pour les groupes. Ils sont modifiables selon la pratique paroissiale. Les habilitations déjà utilisées par les anciennes affectations sont conservées à la migration.

## Intégrité et exploitation

V47 ajoute les liens de source, leur filiation et leur unicité par paroisse/date/horaire, ainsi que les habilitations des intervenants. Les relations avec horaires, personnes et services sont protégées par des clés étrangères composites de paroisse. La table d’habilitations a sa politique RLS et ses privilèges runtime explicites.

Le verrou transactionnel du planning est conservé. La synchronisation réutilise le service de résolution des horaires et groupe les lectures de calendriers par mois ; les affectations, disponibilités et qualifications sont chargées en lot pour contrôler les conflits. Les changements effectifs sont audités. Les mutations SQL directes des horaires sont réconciliées à la consultation suivante ; elles ne passent pas par la notification applicative synchrone.

Les clients web et desktop transmettent l’identifiant de l’ancien créneau lors d’une personnalisation. Un identifiant obsolète ou réutilisé deux fois est refusé. Les anciens clients sans identifiant restent compatibles, avec le rapprochement conservateur décrit ci-dessus.

## Vérifications

La suite backend complète sur PostgreSQL isolé avec les 47 migrations passe : 167 tests au premier passage, puis les tests ciblés incluant deux cas supplémentaires : déplacement d’une date ponctuelle et conservation des messes passées, soit 169 tests distincts sans échec ni erreur. Les contrôles Modulith restent actifs.

Les essais couvrent notamment : génération depuis la grille du tenant, modification d’heure avec équipe conservée, journée personnalisée et retour hebdomadaire, conflit signalé, créneau retiré non publiable, services autorisés, archivage conditionné au remplacement et réutilisation des chorales.

Le navigateur avec API simulée vérifie l’affichage d’une messe source, le début non modifiable dans la fiche, l’affectation filtrée, la publication, l’avertissement après modification, le rattachement d’une chorale et l’absence de débordement mobile. Le desktop vérifie la projection des états retiré/à vérifier : 109 tests, aucun échec ni erreur, dont quatre ignorés selon leurs conditions existantes. Ces essais simulés ne constituent pas une recette authentifiée en production.

L’application automatique des changements ne génère toujours pas de rotations d’équipes ni d’avis CPP/CPAE. Ces mécanismes restent des évolutions distinctes.

## Évolution desktop préparée en 0.2.7

Les [lots 3 et 4](VIE_PASTORALE_ET_REPRISE_LOTS_3_4.md) ajoutent la préparation locale des équipes d’événements actifs en brouillon. Les contrôles de qualification, absence, chevauchement et version restent imposés au serveur ; aucune publication offline.
