# Analyse des documents paroissiaux 2026–2027

Analyse du 1er décembre 2026. Périmètre : contenu des deux fichiers Word et comparaison avec les sources backend, web et desktop du dépôt. Il ne s’agit pas d’une certification des pratiques liturgiques ou comptables ni d’une vérification visuelle de la mise en page Word.

## Sources et méthode

- **D1 : `curé_arrangé.docx`** : 20 tableaux ; rotations des célébrants, communauté sacerdotale, CPP, CPAE, commissions, groupes, événements pastoraux, quêtes, feuilles de messe, acteurs liturgiques et adoration.
- **D2 : `Programe de l’année - Ne pas effacer.docx`** : 8 tableaux ; annuaire, rapport financier de septembre, acteurs dominicaux, de semaine et d’adoration.
- Les paragraphes et les cellules des 28 tableaux ont été lus depuis le XML des documents. Les cellules fusionnées doivent être interprétées avec leur structure, pas comme une simple liste de lignes.
- D2 reprend largement des sections de D1 : deux fichiers ne signifient pas deux programmes à créer. Certaines dénominations diffèrent, notamment une chorale « Sainte Famille » / « Sainte Famille Enfant d’Israël » ; une fusion automatique serait prématurée.
- Les consignes contenues dans les documents sont des règles métier candidates, à rendre configurables et à faire valider localement. Elles ne constituent pas une autorisation de modifier la production, d’envoyer des messages ou de créer des comptes.
- Les noms, coordonnées, affectations, dates et montants ne sont pas des paramètres globaux du logiciel. Aucun enregistrement réel n’a été importé en production.

## Couverture et fonctionnalités à construire

| Besoin observé | État dans le code actuel | Adaptation proposée |
| --- | --- | --- |
| Messes de 06 h, 08 h, 10 h ; exceptions de fête | Horaires hebdomadaires, dates spécifiques et remplacement d’une journée déjà présents | Réutiliser `Horaire` et le programme du jour ; configurer les heures par paroisse |
| Tours dominicaux et solennels des prêtres | Pas de registre de prêtres ni de rotations identifié | Affectations datées, indisponibilités, concélébrants, remplacement et publication |
| Lectures, psaume, Fidei custos, servants, chorale, associations | Registre des chorales présent ; pas de planning complet des acteurs identifié | Services liturgiques configurables, affectation d’une personne ou d’un groupe, plusieurs intervenants par service |
| Programme de semaine et adoration | Créneaux horaires réutilisables ; pas de roulement hebdomadaire des acteurs identifié | Modèles de semaine et exceptions, agenda des offices non eucharistiques |
| CPP, CPAE, commissions, associations | Équipe applicative et chorales présentes ; annuaire pastoral complet non identifié | Structures, membres, responsabilités, mandats et contacts privés |
| Attribution des prêtres, repos et congés | Pas de suivi dédié identifié | Fiche ministérielle et disponibilité sans imposer un compte utilisateur |
| Catéchèse, scrutins, retraites, fêtes, pèlerinage | Pas de programme pastoral structuré identifié | Année pastorale, événements ponctuels/récurrents, plages de dates, états provisoire/confirmé |
| Fiche de messe : intention, demandeur, nom/signature du célébrant | Intentions, suivi célébré et PDF commun web/desktop déjà présents | Compléter le PDF avec célébrant et emplacement de signature ; ne pas confondre signature manuscrite et signature électronique |
| Quêtes par messe, construction, chapelle, semaine, adoration, obsèques, dîmes | Comptes et écritures liés aux demandes/reversements présents ; pas de registre de quêtes ventilé identifié | Registre distinct des recettes paroissiales, rapprochement, validation et états mensuels |
| Rapport annuel et impression des grilles | PDF des intentions présent ; pas de rapport annuel complet identifié | Exports de planning, annuaire autorisé et rapport financier avec filtres par période |

Ces constats reposent sur les sources inspectées ; les rubriques existantes ne prouvent pas à elles seules que les nouveaux parcours sont disponibles dans l’application déployée.

## Règles à modéliser

### Calendrier et équipes liturgiques

Une année pastorale possède des bornes explicites, distinctes de l’année civile. Un événement peut être une messe, une adoration, une confession, une réunion, une retraite ou une célébration de la Passion. La Passion du vendredi saint ne doit pas devenir automatiquement une messe avec honoraires.

Une célébration datée possède un lieu, un début, éventuellement une fin, un type, un état et des affectations. `Horaire` reste la règle de disponibilité des demandes ; il ne doit pas recevoir directement toutes les affectations annuelles, car une même règle hebdomadaire se répète sur plusieurs dates. Les offices sans intentions ne créent pas artificiellement des demandes payantes.

Les rôles liturgiques sont configurables : première lecture, psaume, deuxième lecture si applicable, Fidei custos, servants, chorale, célébrant principal, concélébrants, association. La veillée pascale nécessite plusieurs lecteurs, et non un champ « lecteur » unique. Le document mentionne huit lecteurs : conserver ce besoin local comme modèle configurable, sans en faire une constante universelle.

Préparer une rotation, contrôler les indisponibilités puis publier. Une proposition automatique ne doit pas remplacer une affectation manuelle validée. Pour détecter un conflit réel, utiliser les plages horaires et le lieu ; une affectation à 06 h puis 08 h n’est pas automatiquement un conflit. Une affectation sans heure reste « à compléter ».

Les congés, jours de repos et responsabilités servent au calcul de disponibilité. Les remplacements conservent le titulaire initial, le remplaçant, le motif, l’auteur et la date. Les annotations du document sur les remplacements et sur le prêtre « de semaine » deviennent des règles locales explicites, pas des décisions automatiques irréversibles.

Le planning est explicitement provisoire dans D1, en attente d’avis du CPP et du CPAE pour certaines solennités. Prévoir brouillon, soumis, validé, publié et archivé, avec responsables de validation paramétrables. L’approbation ne se déduit jamais de la présence d’une date dans Word.

### Annuaire et vie pastorale

Une personne peut exercer plusieurs responsabilités et appartenir à plusieurs groupes, avec dates de début et de fin. Une fonction pastorale (curé, lecteur, trésorier du CPP) n’accorde pas automatiquement une permission informatique. Réutiliser l’identité existante quand elle existe ; permettre aussi une personne sans compte applicatif.

Prévoir structures de type CPP, CPAE, commission, chorale, association, mouvement ou fédération. Le document laisse de nombreuses responsabilités et coordonnées vides : ce sont des champs non renseignés, pas des personnes à créer. Ne pas fusionner deux groupes uniquement parce que leur nom contient « Sainte Famille ».

Récurrences nécessaires : tous les mercredis après la messe matinale, premier samedi du mois, dernier dimanche du mois, chaque samedi à 16 h et adoration hebdomadaire. « Après la messe » est une relation avec une célébration, sans heure absolue inventée. Les occurrences traversant deux mois ou deux années doivent conserver leurs dates exactes et le fuseau de la paroisse.

Les fêtes de groupe peuvent avoir une préparation liée (récollection, confession, instruction). Les dates non fixées de Noël des jeunes, pèlerinage, sortie, confirmation et congés restent à planifier. La confirmation dépend du programme de l’archevêché ; ne pas lui attribuer une date calculée sans source.

### Quêtes et rapports financiers

Créer une collecte par paroisse, date de recette, catégorie, lieu et célébration éventuelle. Catégories configurables : première quête, construction, chapelle, adoration, obsèques, dîme, autres. « Const. » est une abréviation à confirmer avant normalisation définitive. Les horaires 06 h/08 h/10 h ne doivent pas être des colonnes fixes en base : ils deviennent des colonnes de présentation du rapport.

Les montants sont stockés en entier de la plus petite unité monétaire, avec devise explicite (XOF pour le contexte actuel), sans nombres flottants. Une cellule vide est « non renseigné », distincte de zéro. Les totaux sont calculés depuis les lignes ; les totaux du document restent conservés comme valeurs de comparaison à l’import.

Cycle proposé : saisie, contrôle/rapprochement, validation, clôture. Une correction après validation produit une contre-écriture ou une correction tracée, jamais un effacement silencieux. La séparation saisie/validation dépend des responsabilités autorisées. Les collectes locales n’augmentent pas automatiquement le solde des reversements SasPay : il s’agit de flux différents. Définir leur articulation comptable avant toute écriture commune.

Empêcher les doublons par identifiant d’opération, notamment après synchronisation desktop. Une clé date/catégorie/messe seule serait trop restrictive si plusieurs comptages ou versements légitimes existent.

## Anomalies et précautions de reprise

| Référence | Observation | Traitement |
| --- | --- | --- |
| D1, tours des prêtres | Créneaux de fêtes et concélébrations sans noms ou heures | Import en brouillon, sans inventer d’affectations |
| D1/D2, acteurs de juin | En-tête « juin 2026 » au-dessus de dates de juin 2027 | Signaler l’écart ; conserver les deux valeurs sources avant correction validée |
| D1, fête paroissiale | Saint Pierre le 29 juin 2027 et célébration de fête le 4 juillet 2027 | Potentiellement fête patronale et célébration reportée ; conserver deux événements liés en attendant confirmation |
| D1/D2, annuaire | Dénominations proches ou variantes, responsabilités vides | Suggestions de rapprochement uniquement ; pas de fusion automatique |
| D1/D2, 6 septembre | 41 100 + 8 080 + 9 800 = **58 980**, total adjacent **85 930** | Périmètre du total à clarifier ; construction séparée de **26 800** (ensemble **85 780**) |
| D1/D2, 13 septembre | Première quête **47 350**, construction **23 375**, total adjacent **65 150** | Total adjacent non rapproché ; toutefois 47 350 + 23 375 + 17 800 + 5 150 = **93 675**, égal au total général affiché |
| D1/D2, 20 septembre | Première quête **66 000**, construction **38 750**, total adjacent **91 950** | Avec adoration 3 450 et dîmes 2 000, somme des montants détaillés **110 200**, contre total général **136 150** ; écart **25 950** à expliquer |
| D1/D2, grilles communes | Programme et septembre financier repris dans les deux fichiers | Détecter les doublons et présenter une comparaison, sans additionner les deux sources |
| D1/D2, calendrier liturgique | Solennités, reports et références de cycle | Validation avec le calendrier diocésain ; ne pas recalculer les règles locales depuis les seuls libellés |

Les écarts financiers ne prouvent pas une erreur de caisse : le périmètre de certains totaux peut être différent ou des montants absents du document. Il faut demander le rapprochement au responsable plutôt que corriger les comptes par supposition.

## Parcours web et desktop cibles

1. **Année pastorale** : choisir la paroisse et la période ; voir calendrier et état de publication ; filtrer messes, offices, réunions et activités.
2. **Équipes et rotations** : sélectionner une date/célébration ; affecter prêtres, lecteurs, chorales et groupes ; voir postes manquants et conflits ; gérer remplacement et historique.
3. **Annuaire pastoral** : gérer structures et mandats ; accès aux coordonnées selon permissions ; les coordonnées privées ne sont pas publiées avec le planning.
4. **Quêtes et recettes** : sélectionner célébration/date ; saisir les lignes et justificatifs ; calculer et rapprocher les totaux ; valider et produire les états mensuels/annuels.
5. **Documents** : imprimer les intentions, le planning mensuel et les états autorisés. Une feuille imprimée avec zone de signature ne constitue pas une signature électronique qualifiée.

Sur le desktop, afficher l’état local/en attente/synchronisé et la date de dernière synchronisation. Le programme publié et l’annuaire autorisé doivent être consultables depuis le cache ; les nouvelles fonctions ne doivent pas être présentées comme utilisables hors connexion tant que leur protocole de synchronisation n’est pas implémenté.

Les mutations offline utilisent UUID d’opération et version de l’objet. Une collision d’affectation doit être présentée à l’utilisateur ; un conflit financier ne doit jamais être résolu par « dernier enregistrement gagnant ». Les validations et clôtures restent en ligne dans une première version. Les mises à jour reçues du backend ne doivent pas écraser un formulaire en cours de saisie.

## Architecture proposée

Prévoir des modules métier fermés `pastoral` (annuaire et événements), `liturgy` (célébrations et affectations) et `collections` (collectes et rapports). Ce sont des **modules cibles**, pas des modules déjà créés. Leur introduction exige des contrats publics vers l’identité, les paroisses, les horaires et les intentions encore regroupés dans `business`. Ne pas accéder directement à ses entités ou dépôts internes, ni ouvrir le module pour contourner la vérification Modulith.

Le découpage doit éviter le cycle `business → liturgy → business` : extraire d’abord les contrats nécessaires, définir le sens des appels et tester le graphe. La logique de permission et le contexte de paroisse restent imposés côté serveur. Les nouvelles tables devront avoir leur isolation RLS, contraintes tenant cohérentes, identifiants publics UUID et journalisation des changements sensibles. Les coordonnées privées et les montants ne vont pas dans les événements publics.

Index à définir selon les requêtes réelles : `(paroisse_id, date_debut)`, affectations par célébration et personne, collectes par paroisse/date/statut. Vérifier les plans SQL sur un jeu représentatif avant d’ajouter des index redondants. Listes paginées, agrégations SQL pour les rapports et exports bornés ; éviter de télécharger une année entière de détails financiers à chaque ouverture.

Étendre les mécanismes existants d’audit, notifications durables et synchronisation incrémentale. Pas de deuxième système parallèle de comptes, d’utilisateurs ou d’horaires. Les rappels sont d’abord des notifications internes ; l’envoi de courriels ou SMS nécessite un paramétrage explicite des destinataires et préférences.

## Lots d’implémentation et critères d’acceptation

| Lot | Livraison | Critères essentiels |
| --- | --- | --- |
| **1 — Planning liturgique** | Célébrations datées, registre minimal des intervenants, rôles configurables, affectations, indisponibilités, publication, grille web et consultation desktop | Représenter un dimanche à 3 messes et une veillée à plusieurs lecteurs ; détecter un chevauchement ; remplacer un célébrant avec historique ; refuser l’accès interparoisse ; publier sans contacts privés |
| **2 — Quêtes** | Catégories, saisie détaillée, rapprochement, validation, rapports mensuels et annuels | Reproduire septembre en brouillon ; signaler les écarts ; distinguer vide/zéro ; empêcher une double synchronisation ; préserver le solde des reversements ; contrôler les droits et l’immutabilité après clôture |
| **3 — Vie pastorale** | CPP/CPAE, commissions, associations, mandats, année pastorale et récurrences | Un membre avec plusieurs responsabilités ; premier samedi/dernier dimanche corrects ; période traversant décembre/janvier ; dates inconnues conservées ; accès restreint aux contacts |
| **4 — Parité desktop et reprise** | Écriture offline des opérations admises, résolution des conflits, import assisté et exports | Connexion interrompue puis reprise sans doublon ; refus d’une permission révoquée ; conflit visible ; aucune publication automatique de données importées |

Pour chaque lot : migrations testées sur base isolée, tests RLS/permissions et métier, contrôle Modulith, vérification web/desktop et documentation. L’import Word est assisté : aperçu des lignes, erreurs et doublons, rapprochement avec l’existant, validation puis seulement écriture. Les fichiers originaux restent inchangés.

## Points restant à confirmer avant activation

- Qui valide le programme et qui le publie ? Avis CPP/CPAE bloquant ou consultatif ?
- Durées et lieux nécessaires aux conflits d’affectation ; traitements des congés et remplacements.
- Périmètre exact des totaux financiers, signification de « Const. », catégories et droits de validation.
- Date de la fête célébrée en paroisse ; dates non fixées et référentiel diocésain.
- Identité des groupes aux noms proches ; visibilité des coordonnées et éventuelles dates personnelles des prêtres.

Ces points ne bloquent pas la conception ni les premiers modèles en brouillon. Ils bloquent les automatismes concernés et la reprise définitive des données réelles.

## Repères dans le dépôt

- `Backend/.../business/entities/Horaire.java` et `Frontend/church-frontend/src/pages/admin/celebrations/DailyProgrammePage.jsx` : horaires et exceptions du jour.
- `Backend/.../business/controller/CelebrationController.java`, `business/service/FeuilleCelebrationService.java` : intentions et confirmation de célébration.
- `Backend/src/main/java/com/missanye/printing/CelebrationSheetPdf.java` et `Desktop/.../service/IntentionSheet.java` : moteur PDF commun.
- `Backend/.../business/entities/Chorale.java` : annuaire actuel des chorales.
- `Backend/.../business/entities/EcritureComptable.java`, `business/enums/TypeEcriture.java`, `business/controller/ComptabiliteController.java` : écritures et reversements actuels.
- `Desktop/src/main/java/com/missanye/desktop/admin/ParishAdministration.java` : programme, chorales et compte disponibles dans les rubriques existantes.
- `docs/SPRING_MODULITH.md` : frontières actuelles des cinq modules.

## Suite des lots 3 et 4

Le périmètre implémenté, les parcours web/desktop, les garanties de reprise et les limites de l’import assisté sont décrits dans [Vie pastorale et reprise — lots 3 et 4](VIE_PASTORALE_ET_REPRISE_LOTS_3_4.md). Les documents sources restent des références ; aucune donnée réelle n’est reprise automatiquement.
