# Agenda commun, programmes des groupes et catéchèse

Suite du [suivi des équipes](SUIVI_EQUIPES_ET_CLERGE.md) et de la [vie pastorale](VIE_PASTORALE_ET_REPRISE_LOTS_3_4.md). Migrations `V63` (ouvertures), `V64` (programmes), `V65` (catéchèse).

## Ouverture paroisse par paroisse

Deux ouvertures de plus, fermées partout par défaut, décidées par la plateforme depuis la fiche de la paroisse et inscrites au journal.

| Colonne de `paroisse` | Ouvre | Fermé |
|---|---|---|
| `parish_life` | Menu regroupé, Agenda, Groupes et chorales, lien du responsable | Menu et écrans d'avant |
| `catechism` | Catéchèse, appel, comptes de catéchiste | 404, et le rôle `CATECHISTE` est refusé |

Refermer ne supprime rien. Le serveur contrôle chaque appel ; `GET /auth/me` donne les droits réels.

## Menus

Le travail de tous les jours reste visible, le reste est rangé en trois groupes : Finances, Vie de la paroisse, Réglages. Un seul groupe est ouvert à la fois. La secrétaire garde les paiements sous la main, le comptable ses comptes, le catéchiste n'a que l'appel, son groupe et l'agenda (`components/admin/adminNav.js`).

## Programmes et agenda

- À sa création, un groupe reçoit un type : association, mouvement, groupe de prière, chorale, commission, conseil ou autre.
- Chaque groupe a un programme par année. Le secrétariat le saisit, ou le responsable le remplit avec son lien, ligne par ligne ou depuis un fichier Word ou Excel relu avant l'envoi.
- Le lien du responsable ne montre que son groupe. Il voyage après `#` et dans l'en-tête `X-Lien-Programme`, jamais dans une adresse envoyée au serveur. En donner un nouveau ferme l'ancien.
- Seul le clergé valide (`program:validate`). Un lieu déjà pris est signalé et doit être réglé ou accepté en connaissance de cause.
- L'agenda (`agenda:read`) réunit les messes, les activités validées et les séances de catéchèse. Après la date, on note si l'activité a eu lieu, a été reportée ou annulée ; le bilan en découle.

## Catéchèse

- Durées par défaut : trois ans avant la première communion, un an avant la confirmation, un an pour les adultes. Chaque paroisse les change.
- L'année va d'octobre à juin et porte le numéro de son début. Préparer l'année suivante fait passer tout le monde sauf les personnes décochées ; l'année en cours continue.
- Une fiche au nom proche est proposée avant d'en créer une deuxième.
- L'appel part de la liste complète : on décoche les absents. Trois absences de suite sont signalées.
- Sacrements : la liste dit ce qui manque. Le secrétariat prépare, seul le curé admet (`catechism:admit`), un par un s'il reste un point à vérifier. La célébration se note ensuite pour tous les admis.

| Droit | Qui | Voit |
|---|---|---|
| `catechism:manage` | secrétariat, administrateur, clergé | les fiches de la paroisse |
| `catechism:teach` | les mêmes, et le catéchiste | le catéchiste : les noms et les présences de ses groupes, rien d'autre |
| `catechism:admit` | curé | l'admission aux sacrements |

Ces fiches concernent surtout des enfants :
- la plateforme et le comptable n'y ont pas accès ;
- aucun nom ne paraît dans l'agenda, sur le site public ni dans le journal ;
- l'accord du parent est noté sur la fiche ;
- une fiche créée par erreur se supprime, une fiche qui a une histoire se garde avec la date du départ.

## À confirmer avec les paroisses

La durée du parcours des adultes, la personne qui valide les programmes, et la gratuité de l'inscription à la catéchèse.
