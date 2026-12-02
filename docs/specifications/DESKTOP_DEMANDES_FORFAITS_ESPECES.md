# Desktop — demandes, forfaits et espèces

Correction préparée en 0.2.8. Pas de migration SQL. Les règles de création web et de paiement en ligne du web ne changent pas.

## Calendrier et montant

Pour une demande à une célébration, le créneau sélectionné impose sa nature d’honoraire lorsqu’elle est renseignée. À défaut : dimanche → tarif dominical ; autre jour → tarif ordinaire. Un choix spécial explicite est conservé en l’absence d’un honoraire de créneau contradictoire, conformément au backend.

Le changement de date réévalue le forfait, même après une sélection manuelle antérieure. Le choix explicite d’un forfait dominical recherche la prochaine date compatible avec le type, les jours du forfait, les horaires actifs et le délai minimum. L’affichage du forfait et du montant est actualisé avant la finalisation. Le choix d’un autre créneau à la même date n’est pas remplacé par l’honoraire d’une autre messe.

Si le forfait requis n’existe pas ou est inactif, l’application présente une erreur ; elle ne conserve pas silencieusement un tarif inférieur. Le contrôle local final refuse aussi un ancien brouillon ordinaire pour une célébration dominicale. Aucun reçu local ni encaissement ne peut être produit avant validation de cette cohérence. Le montant confirmé doit toujours correspondre au catalogue courant du poste ; le serveur conserve ses propres contrôles à la synchronisation.

Triduum, neuvaine et trentaine conservent leur formule, leur nombre de célébrations et les règles de période : traverser un dimanche ne transforme pas une série en demande dominicale unitaire. Les dates ponctuelles du programme permettent les exceptions de jours prévues par le backend ; les messes uniques imposent leur horaire et interdisent de les contourner par une heure personnalisée. Les heures personnalisées restent limitées aux forfaits spéciaux qui les autorisent.

## Espèces uniquement sur le desktop

Le sélecteur affiche uniquement les modes actifs dont `mode=ESPECES`. Le libellé n’est jamais utilisé pour déterminer le mode : un mode Flooz nommé « Espèces » est refusé. En l’absence de métadonnée fiable ou de mode espèces actif, il faut actualiser/configurer le catalogue.

Les actions de paiement en ligne et de rapprochement en ligne sont masquées et désactivées dans le desktop. La liste peut continuer à consulter les demandes et règlements créés sur le web. La finalisation locale vérifie le mode espèces et l’API `/desktop/operations` refuse une nouvelle création avec un autre mode. Une réponse déjà enregistrée d’une ancienne opération reste rejouable afin de préserver les confirmations et historiques existants.

Les opérations financières déjà enregistrées ne sont ni réécrites ni converties silencieusement. Les règles de validation des demandes spéciales et de contrôle des droits restent applicables à l’encaissement en espèces.

## Validation

Tests du planificateur : dimanche, tarif manquant, créneau choisi parmi plusieurs natures, exceptions datées, prochain dimanche, délais et séries traversant un dimanche. Tests métier : brouillon sous-tarifé et mode non espèces refusés avant reçu local. Parcours JavaFX : choix Dominicale, date compatible, montant, retour à une date ordinaire et absence de choix de paiement en ligne. Test HTTP : refus d’une création desktop Flooz et conservation du parcours web existant.
