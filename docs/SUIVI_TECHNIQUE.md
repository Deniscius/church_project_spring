# Suivi technique

Espace du concepteur : **Administration → Contrôle → Suivi technique** (`/admin/suivi-technique`).
Réservé au super administrateur (`system:admin`) ; ni le comptable ni les paroisses n'y ont accès.

## En cas de panne

1. **Lire la première ligne** : elle nomme l'élément en panne.
2. **Ouvrir l'incident** le plus récent : lieu, erreur, trace, version en service.
   Si une personne a transmis une « Référence support », la coller dans le champ de recherche.
3. **Regarder « Arrêts et redémarrages »** pour l'heure exacte et la durée.
4. Corriger, puis « Marquer comme résolu ». Si la même erreur revient, l'incident se rouvre seul.

**Si la page ne répond pas**, le serveur lui-même est arrêté : lire ses journaux chez l'hébergeur (Render),
puis l'état de la base (Neon). Quand personne n'utilise l'application, les mesures attendent en mémoire et sont écrites à la prochaine activité ou au début de l'heure suivante. Après la reprise, l'arrêt apparaît dans la page.

## Ce qui est enregistré

| Élément | Origine | Conservation |
|---|---|---|
| Mesures (requêtes, erreurs, durées, mémoire, connexions à la base) | une fois par minute | 30 jours |
| Incidents du serveur et des tâches automatiques | erreurs déjà écrites dans les journaux | 90 jours |
| Erreurs d'affichage | navigateur des visiteurs | 30 jours |

Aucun appel n'est à ajouter dans le code métier : `log.error("…", exception)` suffit. Les avertissements
(`log.warn`) sont pris en compte pour les paiements, la facturation, la comptabilité et les notifications.

Les incidents et mesures attendent en mémoire si la base est injoignable et sont écrits à son retour.

## Confidentialité

Les valeurs des messages ne sont pas conservées. E-mails, téléphones, codes, identifiants, jetons et
paramètres d'adresse sont masqués avant l'enregistrement (`Redactor`). Ce masquage est une seconde
protection : ne jamais écrire de donnée personnelle dans un message d'erreur.

## Limites

- Un serveur totalement arrêté ne peut prévenir personne. Pour être alerté, brancher une surveillance
  externe sur `/actuator/health`.
- Une erreur qui empêche le serveur de démarrer n'est visible que dans les journaux de l'hébergeur.
- Un arrêt brutal peut perdre les dernières secondes d'incidents (écriture toutes les 10 secondes).
- Un arrêt de moins de trois minutes apparaît comme un redémarrage.
- « Adresses à examiner » repart de zéro à chaque démarrage.

## Technique

Module `monitoring` (dépend seulement de `shared`), tables `monitoring_snapshot` et `monitoring_incident` (V49).
Réglages facultatifs : `app.monitoring.snapshot-ms`, `app.monitoring.flush-ms`, `app.monitoring.version`
(par défaut `RENDER_GIT_COMMIT`, fourni par Render).
