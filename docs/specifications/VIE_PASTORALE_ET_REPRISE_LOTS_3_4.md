# Vie pastorale et reprise — lots 3 et 4

Implémentation sur la branche `feat/pastoral-life-desktop-recovery`, après le lot 2. Cette fiche décrit le code ; elle ne vaut pas confirmation de déploiement. Migration V48 additive, version desktop préparée 0.2.7. Aucun nom, numéro, mandat, montant ni calendrier des fichiers Word n’est importé en production.

## Parcours

La rubrique **Vie pastorale** (`/admin/pastorale`) contient Activités, Personnes, Structures, Mandats et Années pastorales. Créer l’année, les structures et les personnes, puis les mandats et activités. Une personne peut avoir plusieurs mandats ; une responsabilité pastorale n’accorde aucun droit informatique. Les identités liturgiques existantes sont réutilisées. Une chorale existante se rattache par identifiant, jamais par rapprochement automatique du nom.

L’année possède ses bornes et son fuseau. Les activités peuvent rester sans date ; elles ne sont alors pas confirmables. Les récurrences admises sont hebdomadaire, même date du mois, premier ou dernier jour de semaine du mois. Une date mensuelle inexistante est omise : le 31 ne devient pas artificiellement le 28 février. Une période peut traverser décembre/janvier. Les occurrences restent dans les bornes de la période et sont exprimées dans le fuseau de l’année ; aucune heure n’est inventée.

Une activité « après une messe » référence une messe datée existante du planning, sans récurrence ni heure fixe. Sa projection suit la fin prévue de la messe, pas sa fin réelle. Si la messe est déplacée ou retirée, l’agenda signale le lien à vérifier et interdit une nouvelle confirmation tant que le lien est invalide. Les messes utilisent actuellement Africa/Lome ; l’année liée doit avoir ce même fuseau. Ouvrir le planning liturgique pour matérialiser les créneaux du programme avant de les sélectionner.

Le web actualise les données toutes les 30 secondes sans réinitialiser un éditeur ouvert. La modification conserve la version chargée à l’ouverture ; un conflit n’est pas remplacé par la nouvelle version en arrière-plan. La confirmation, l’annulation et le retour en brouillon des activités se font séparément en ligne.

## Droits et confidentialité

| Rôle | Consultation | Préparation | Coordonnées privées | Confirmation |
| --- | --- | --- | --- | --- |
| ADMIN, CURE, VICAIRE | Oui | Oui | Oui | Oui |
| SECRETAIRE | Oui | Oui | Oui | Non |
| COMPTABLE_LOCAL | Oui | Non | Non | Non |
| Rôles plateforme | Aucun droit pastoral ajouté | Non | Non | Non |

Le serveur vérifie les permissions et le périmètre paroissial. Les tables pastorales ont RLS et références composites par paroisse. Les audits SQL conservent les identifiants et versions sans recopier les coordonnées ou textes privés. Les contacts sont servis uniquement avec `pastoral:contacts`, hors cache HTTP. Ils ne sont jamais conservés dans le cache desktop ni dans ses opérations locales. Une correction locale du nom préserve les contacts existants.

Les sous-domaines restent internes au module fermé `business`, conformément aux frontières Modulith actuelles. Aucune ouverture de module ni duplication de comptes, d’horaires ou de système d’audit.

## Desktop et reprise

La rubrique **Vie pastorale et annuaire** propose les mêmes fiches de base. **Quêtes et recettes** prépare les comptages ordinaires en brouillon d’un mois ouvert ; **Planning liturgique** prépare les équipes des événements actifs en brouillon. Le contrôle financier, les contre-écritures, la clôture et la publication ne sont pas des opérations offline.

Les opérations passent par le journal chiffré et la synchronisation existants : `PASTORAL`, `COLLECTION_DRAFT`, `LITURGY_ASSIGNMENTS`. Une opération et sa réponse serveur sont enregistrées dans la même transaction. Une réponse réseau perdue garde son UUID initial. Un nouvel essai vérifie à nouveau les droits et l’accès à la paroisse, y compris avant de retourner une réponse déjà conservée. Les nouveaux types sont liés à leur auteur ; ils ne sont ni affichés ni envoyés par un autre compte dans le journal partagé.

Une permission retirée bloque l’envoi. Une version périmée conserve la saisie dans **À rapprocher**. Actualiser le mois en ligne, puis **Actualiser le journal local** et **Comparer ma saisie avec le serveur**. Le dialogue présente les deux copies ; reprendre la saisie ouvre un formulaire pour révision explicite avec la version affichée. Un nouvel UUID remplace l’opération refusée, qui est conservée ; il n’existe pas de résolution financière par « dernier écrit gagnant ».

Après mise en attente, le formulaire est verrouillé pour éviter un double clic créant deux opérations. Une nouvelle fiche ou une autre sélection ouvre un nouveau formulaire. Le journal principal affiche les confirmations et blocages. Le cache est borné par compte, paroisse et mois, avec date de récupération. Les consultations sont plafonnées à 2 000 personnes, structures ou mandats, 100 années, 1 000 activités et 5 000 occurrences sur une période de 371 jours maximum ; un dépassement produit une erreur explicite et ne tronque pas les données. Les changements utilisent l’horloge de synchronisation existante, sans second mécanisme de révision.

## Import assisté et exports

L’import DOCX est disponible sur le web et, en ligne, dans le desktop. Le serveur examine les tableaux en lecture seule : choix d’une cellule puis vérification dans une fiche Personne, Structure ou Activité. Les autres colonnes, dates, références et responsabilités se renseignent explicitement. Un nom identique est signalé avant une nouvelle création. Il ne s’agit pas d’une conversion automatique de tout le document ni d’une fusion de groupes aux noms proches.

Les activités reprises restent en brouillon ; aucune publication ni confirmation implicite. Les montants et totaux discordants des documents ne sont pas importés automatiquement : les comptages réels restent soumis au rapprochement du registre des quêtes. Les fichiers d’origine restent inchangés. L’API permet une confirmation atomique de 1 à 100 nouvelles fiches ; l’interface accompagne les fiches une par une.

Extraction bornée : DOCX 2 Mo, archive décompressée 8 Mo, 300 entrées, 1 000 lignes, 50 colonnes, 2 000 caractères par cellule. Lecture XML en flux, DTD, entités externes et tableaux imbriqués refusés ; aucun script, lien externe ou instruction du document n’est exécuté.

Les exports CSV de consultation omettent les contacts et protègent les cellules commençant par une formule. Le rapport financier consolidé reste celui du registre des quêtes ; l’export desktop inclut les états et détails du comptage, sans transformer les brouillons en recettes validées.

## Vérification

Migrations sur PostgreSQL isolé, tests des récurrences, de RLS, des accès interparoisses, de la confidentialité, des versions et des réponses perdues ; contrôle Modulith ; tests desktop et formulaire natif sans réseau ; lint/build frontend et parcours navigateur simulé web/mobile. Les tests et aperçus utilisent des identités fictives et ne modifient pas la production.
