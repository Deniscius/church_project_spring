# Suivi des équipes liturgiques et clergé

Complète le [planning liturgique](PLANNING_LITURGIQUE_LOT_1.md) et son [rattachement au programme](LITURGIE_PROGRAMME_ET_INTERVENANTS.md). Migration `V62`.

## Règles

- Chaque affectation porte une réponse : en attente, confirmée ou indisponible. Un silence n'est jamais compté comme un oui.
- Changer l'heure ou le jour d'une messe remet les réponses en attente. Une absence libère les messes concernées, rouvre l'équipe et les fait remonter dans « À régler ».
- Chaque paroisse décide quand un service est attendu : à chaque messe, le dimanche et les jours de fête, au besoin, jamais. Rien n'est propre à une paroisse dans le code.
- Le psaume est chanté par la chorale tant que la paroisse ne le confie pas à une personne.
- Un groupe peut en réunir plusieurs ; chacun répond pour lui-même.
- Une personne indisponible ou l'absence de célébrant bloque la validation. Une réponse ou un service manquant avertit sans bloquer.
- Les présences se notent après le début de la messe. Elles gardent la personne prévue et celle qui l'a remplacée.
- Un prêtre qui part garde son histoire. Son compte s'arrête après son dernier jour, seulement si la personne qui note le départ gère les comptes.
- Aucun message n'est envoyé à cette étape.

## Droits

| Permission | Rôles | Ce qu'elle permet |
|---|---|---|
| `schedule:read` | Toute la paroisse | Consulter |
| `liturgy:manage` | Curé, vicaire, secrétaire, administrateur | Équipes, réponses, présences, absences, clergé |
| `liturgy:validate` | Curé, vicaire | Valider une équipe |
| `schedule:manage` | Administrateur | Régler les services de la paroisse |

## API

| Méthode | Chemin | Rôle |
|---|---|---|
| `PUT` | `/paroisses/{id}/liturgie/evenements/{messe}/reponse` | Noter une réponse |
| `PUT` | `/paroisses/{id}/liturgie/evenements/{messe}/psaume` | Psaume chanté ou lu |
| `PUT` | `/paroisses/{id}/liturgie/evenements/{messe}/deroulement` | Noter les présences |
| `GET`, `POST` | `/paroisses/{id}/clerge` | Liste et ajout |
| `PUT`, `DELETE` | `/paroisses/{id}/clerge/{membre}` | Corriger, retirer |
| `PUT` | `/paroisses/{id}/clerge/{membre}/depart` | Nouvelle nomination |
| `PUT` | `/paroisses/{id}/clerge/visibilite` | Montrer ou cacher aux fidèles |
| `GET` | `/paroisses/public/{id}/clerge` | Noms et fonctions seulement |

Chaque écriture envoie la version lue ; une version dépassée est refusée. `clergy_member` et `liturgy_group_member` sont protégées par RLS, comme les autres tables de la paroisse.
