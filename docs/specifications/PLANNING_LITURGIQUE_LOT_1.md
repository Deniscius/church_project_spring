# Planning liturgique — premier lot

## Livraison locale

Branche `feat/liturgical-planning`, préparée à partir de `master`. Les fichiers Word restent inchangés ; aucune personne, affectation ou recette réelle n’a été importée. La livraison utilise une PR vers `master`, les contrôles CI puis les déploiements Render/Vercel et la publication Windows 0.2.5. Les résultats effectifs sont vérifiés au terme de la livraison.

L’analyse de référence est [le cahier d’adaptation](PARCOURS_PAROISSIAL_DOCUMENTS_2026_2027.md).

## Fonctions disponibles

- Web : nouvelle rubrique **Planning liturgique**, route `/admin/liturgie`, accessible avec `schedule:read`. Les écritures nécessitent `schedule:manage` et l’accès à la paroisse ; la restriction existante du comptable plateforme au catalogue modèle est conservée.
- Programme mensuel : messes, adoration, confessions, réunions, Passion et autres offices. Début, fin et lieu explicites ; pas d’heure inventée depuis les fichiers Word.
- Création d’intervenants personnes, prêtres ou groupes, sans compte applicatif obligatoire. L’API permet aussi de rattacher une chorale existante par son UUID, avec vérification de paroisse et déduplication du rattachement.
- Services configurables ; plusieurs lecteurs sur le même service. Pour une messe publiée, un seul célébrant principal, de catégorie prêtre, est obligatoire. Les autres besoins d’équipe sont laissés au discernement local dans cette version.
- Affectations manuelles, contrôles d’indisponibilité et de chevauchement dans la même paroisse. Deux messes consécutives sans chevauchement sont autorisées. Un même intervenant peut remplir plusieurs services d’un événement.
- États brouillon, publié, annulé. Repasser en brouillon avant modification. Une annulation est conservée et libère les intervenants ; sa restauration n’est pas proposée.
- Remplacements par révision complète de l’équipe avec motif ; historique avant/après conservé intégralement, affichant les 100 dernières révisions numérotées et protégé contre UPDATE/DELETE en base. Les versions empêchent l’écrasement d’une modification concurrente. Le chargement du planning utilise une transaction de lecture cohérente pour que les équipes et leurs versions proviennent du même instant.
- Indisponibilités jusqu’à 370 jours. Remplacer d’abord une personne déjà affectée avant de saisir son absence.
- Desktop : rubrique **Planning liturgique du mois**, consultation des événements, lieux, statuts et équipes. Actualisation périodique quand la rubrique est active et connectée ; cache par compte, paroisse et mois, consultable hors connexion après un premier chargement. L’édition reste sur le web.
- Le web interroge le backend toutes les 30 secondes. Les formulaires d’édition gardent leur version initiale : une actualisation ne remplace pas leur contenu ; une sauvegarde devenue obsolète est refusée par le backend.

« Publié » signifie publié aux utilisateurs autorisés de la paroisse. Aucun nouvel agenda public anonyme n’est exposé.

## Architecture et données

Cette étape se trouve dans `business.service.liturgy` : elle utilise les contrats internes existants sans ouvrir de nouveau module ni créer de cycle Modulith. La séparation future en module `liturgy` nécessite d’abord d’extraire les interfaces vers les paroisses et l’identité ; elle reste une étape distincte.

Migration **V45** : participants, services, événements, affectations, absences et révisions. Toutes les nouvelles tables ont une politique RLS ; les relations entre événements, personnes et services portent le même identifiant de paroisse. Un lien vers une chorale utilise également une clé étrangère composite. Les écritures du planning sont sérialisées par paroisse au sein de la transaction pour empêcher deux affectations simultanées de contourner le contrôle de conflit.

L’audit applicatif utilise le journal existant. Des déclencheurs couvrent également les mutations SQL directes, en limitant les champs copiés aux identifiants, périodes, types, statuts et versions. Les noms et textes libres ne sont pas copiés dans ces changements d’audit. Les motifs et identifiants d’affectation complets restent dans le registre de révisions privé.

La migration accorde explicitement les privilèges sur les nouvelles tables au rôle de production établi `missanye_runtime` s’il existe. Pour une autre identité runtime, appliquer les privilèges appropriés via le script de provisioning ; ce script conserve désormais la restriction append-only du registre de révisions.

Les événements n’altèrent ni les horaires de réservation, ni les intentions déjà déposées, ni la comptabilité. Une célébration de la Passion ne génère aucun paiement. Il faut encore définir le rapprochement entre événement liturgique et créneau réservable avant de les lier automatiquement.

## Vérifications réalisées

- Backend : suite complète sur PostgreSQL 17 isolé, avec les 45 migrations ; **149 tests, aucun échec, aucune erreur, aucun test ignoré**.
- Nouveaux scénarios : messe avec huit lecteurs, publication, remplacement et historique, version obsolète, absence, chevauchement, horaires consécutifs, période traversant un mois, permission de lecture seule, refus d’accès interparoisse, RLS sans contexte/avec contexte, clés étrangères interparoisse et immutabilité des révisions.
- Frontend : lint et build ; parcours navigateur avec réponses API simulées pour création → affectation → publication ; contrôle à 1365 px et 390 px, sans erreur JavaScript ni débordement horizontal. Ce contrôle ne constitue pas un test navigateur avec une session réelle sur le backend.
- Desktop : **107 tests, zéro échec et zéro erreur, dont 4 tests ignorés par leurs conditions existantes**. Le nouveau test vérifie la projection du mois et l’exclusion des coordonnées privées du cache.
- Le contrôle Modulith reste inclus dans la suite backend.

## Limites et suite

La génération automatique de rotations, les validations CPP/CPAE, l’annuaire avec mandats et coordonnées, les notifications et les exports annuels ne sont pas livrés dans ce lot. Le registre des quêtes et le calendrier pastoral relèvent des lots suivants. Les signatures et le rendu PDF existant n’ont pas été modifiés.

La première version crée des intervenants mais ne propose pas encore leur édition/archivage ; la création de doublons de noms reste possible, car un nom seul ne garantit pas l’identité. La modification des codes de service et la publication hors ligne ne sont pas proposées. La consultation est bornée à 1000 événements par période, 2000 intervenants et 2000 indisponibilités ; en cas de dépassement, l’API refuse une réponse tronquée.

Pour la recette, utiliser des personnes fictives et une base isolée. Vérifier la saisie avec un compte autorisé, la consultation desktop et le remplacement d’un célébrant. Avant activation en production, valider les responsables de publication et la convention de durée/lieu ; les fichiers sources indiquent encore un planning provisoire.

## Évolution locale suivante

Le [rattachement au programme et la nouvelle gestion des intervenants](LITURGIE_PROGRAMME_ET_INTERVENANTS.md) complètent ce lot. Ces changements sont locaux et ne font pas encore partie de la version publiée décrite précédemment.
